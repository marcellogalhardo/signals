package dev.marcellogalhardo.signals.core

import kotlinx.atomicfu.locks.synchronized

/**
 * Receiver passed to [effect] blocks for registering teardown callbacks.
 *
 * Replaces JS `effect(() => () => cleanup)` return convention, which is ambiguous in Kotlin
 * between `() -> Unit` and `() -> (() -> Unit)?`.
 */
public interface EffectScope {
    /**
     * Registers [block] to run before next effect re-execution and on final [AutoCloseable.close].
     * Multiple callbacks run in reverse registration order (LIFO).
     */
    public fun onClose(block: () -> Unit)
}

/**
 * Runs [block] immediately and re-runs whenever any signal read inside it changes.
 *
 * Use [EffectScope.onClose] inside [block] to release resources before re-run or close.
 * Call returned [AutoCloseable.close] to stop effect and run pending callbacks.
 */
public fun effect(block: EffectScope.() -> Unit): AutoCloseable =
    synchronized(graphLock) {
        val effect = EffectImpl(block)
        effect.start()
        effect
    }

/** Internal helper backing [Signal.subscribe]: tracks only [target] and runs [listener] untracked. */
internal fun <T> subscribeSignal(
    target: Signal<T>,
    listener: (T) -> Unit,
): AutoCloseable = effect {
    val current = target.value
    untracked { listener(current) }
}

/** Reactive effect node queued into [batchedEffect] when any tracked source changes. */
internal class EffectImpl(
    private val block: EffectScope.() -> Unit,
) : Subscriber, EffectScope, AutoCloseable {

    override var flags: Int = TRACKING
    override var sources: LinkNode? = null

    /** Next dirty effect in [batchedEffect] singly-linked flush queue. */
    var nextBatchedEffect: EffectImpl? = null

    private var cleanups: MutableList<() -> Unit>? = null

    override fun onClose(block: () -> Unit) {
        val list = cleanups ?: ArrayList<() -> Unit>(2).also { cleanups = it }
        list.add(block)
    }

    /** Runs initial execution; closes automatically if initial run throws. */
    fun start() {
        try {
            callback()
        } catch (err: Throwable) {
            close()
            throw err
        }
    }

    /** Runs pending cleanups, re-tracks dependencies, and executes [block]. */
    fun callback() {
        if ((flags and RUNNING) != 0) {
            throw IllegalStateException("Cycle detected")
        }
        if ((flags and DISPOSED) != 0) return

        val prevContext = evalContext
        runCleanups()

        flags = flags or RUNNING
        try {
            prepareSources(this)
            evalContext = this
            block(this)
        } finally {
            evalContext = prevContext
            cleanupSources(this)
            flags = flags and RUNNING.inv()
            if ((flags and DISPOSED) != 0) {
                unsubscribeAllSources()
                runCleanups()
            }
        }
    }

    /** Enqueues this effect into [batchedEffect] once per notification wave. */
    override fun notifyChange() {
        if ((flags and NOTIFIED) == 0) {
            flags = flags or NOTIFIED
            nextBatchedEffect = batchedEffect
            batchedEffect = this
        }
    }

    /** Marks effect closed, detaches from all upstream sources, and runs registered cleanups. */
    override fun close() {
        synchronized(graphLock) {
            if ((flags and DISPOSED) != 0) return
            flags = flags or DISPOSED

            // If closing self mid-execution, callback's finally block finishes teardown.
            if (evalContext !== this) {
                unsubscribeAllSources()
                runCleanups()
            }
        }
    }

    /** Unsubscribes every tracked upstream [LinkNode] and clears source list. */
    private fun unsubscribeAllSources() {
        var node = sources
        while (node != null) {
            node.source.unsubscribeNode(node)
            node = node.nextSource
        }
        sources = null
    }

    /** Runs registered teardown callbacks untracked in LIFO order, rethrowing first failure. */
    private fun runCleanups() {
        val list = cleanups ?: return
        cleanups = null
        if (list.isEmpty()) return

        // Clear evalContext so reads inside teardown callbacks do not register dependencies.
        val prevContext = evalContext
        evalContext = null
        var firstError: Throwable? = null
        try {
            // LIFO order ensures inner resources close before outer ones.
            for (i in list.lastIndex downTo 0) {
                try {
                    list[i]()
                } catch (err: Throwable) {
                    if (firstError == null) {
                        firstError = err
                    }
                }
            }
        } finally {
            evalContext = prevContext
        }
        if (firstError != null) {
            throw firstError
        }
    }
}
