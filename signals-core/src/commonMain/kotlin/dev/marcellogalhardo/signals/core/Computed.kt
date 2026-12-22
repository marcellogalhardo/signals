package dev.marcellogalhardo.signals.core

import kotlinx.atomicfu.locks.synchronized

/**
 * Creates lazy, memoized [Signal] derived from other signals read inside [compute].
 *
 * Does not execute [compute] until first read. Recomputes only when tracked upstream signal
 * actually changes value, with glitch-free diamond propagation and automatic stale-edge pruning.
 */
public fun <T> computed(compute: () -> T): Signal<T> =
    ComputedImpl(compute, noOpCallback(), noOpCallback())

/**
 * Creates lazy, memoized [Signal] derived from other signals read inside [compute].
 *
 * [onActive] runs when subscribers transition from `0` to `1`, and [onInactive] runs when
 * subscribers transition from `1` to `0`. Both callbacks run untracked and outside graph locks.
 */
public fun <T> computed(
    onActive: Signal<T>.() -> Unit = noOpCallback(),
    onInactive: Signal<T>.() -> Unit = noOpCallback(),
    compute: () -> T,
): Signal<T> = ComputedImpl(compute, onActive, onInactive)

/** Lazy derived [Signal] that caches its last value or thrown error and pulls upstream on read. */
private class ComputedImpl<T>(
    private val compute: () -> T,
    private val onActive: Signal<T>.() -> Unit,
    private val onInactive: Signal<T>.() -> Unit,
) : SignalNode(), Signal<T>, Subscriber {

    override val hasLifecycleCallbacks: Boolean =
        !isNoOpCallback(onActive) || !isNoOpCallback(onInactive)

    override fun fireLifecycle(active: Boolean) {
        if (active) {
            onActive()
        } else {
            onInactive()
        }
    }

    /** Cached result of [compute], or thrown [Throwable] when [HAS_ERROR] flag is set. */
    private var internalValue: Any? = null

    /** Snapshot of [globalVersion] at last [refresh]; skips upstream walk when unchanged. */
    private var lastGlobalVersion: Int = globalVersion - 1

    override var flags: Int = OUTDATED
    override var sources: LinkNode? = null

    override val value: T
        get() = withGraphLock {
            if ((flags and RUNNING) != 0) {
                throw IllegalStateException("Cycle detected")
            }
            val wasUninitialized = version == 0
            val node = addDependency(this)
            check(refresh()) { "Cycle detected" }
            if (wasUninitialized && targets != null && hasLifecycleCallbacks) {
                // On cold 0 -> 1 subscribe, upstream sources attach during refresh();
                // move this node to tail so upstream activates before downstream.
                requeueLifecycleAtTail(this)
            }
            if (node != null) {
                node.version = version
            }
            if ((flags and HAS_ERROR) != 0) {
                throw internalValue as Throwable
            }
            @Suppress("UNCHECKED_CAST")
            internalValue as T
        }

    override fun peek(): T = untracked { value }

    override fun subscribe(listener: (T) -> Unit): AutoCloseable =
        subscribeSignal(this, listener)

    /** Re-evaluates [compute] only if an upstream source version actually changed. */
    override fun refresh(): Boolean {
        flags = flags and NOTIFIED.inv()

        if ((flags and RUNNING) != 0) {
            return false
        }

        // Actively tracking and not marked outdated means cached value is guaranteed fresh.
        if ((flags and (OUTDATED or TRACKING)) == TRACKING) {
            return true
        }
        flags = flags and OUTDATED.inv()

        if (lastGlobalVersion == globalVersion) {
            return true
        }
        lastGlobalVersion = globalVersion

        flags = flags or RUNNING
        if (version > 0 && !needsToRecompute(this)) {
            flags = flags and RUNNING.inv()
            return true
        }

        val prevContext = evalContext
        try {
            prepareSources(this)
            evalContext = this
            val newValue = compute()
            if ((flags and HAS_ERROR) != 0 || internalValue != newValue || version == 0) {
                internalValue = newValue
                flags = flags and HAS_ERROR.inv()
                version++
            }
        } catch (err: Throwable) {
            // Cache error so repeated reads rethrow without recomputing until upstream changes.
            internalValue = err
            flags = flags or HAS_ERROR
            version++
        } finally {
            evalContext = prevContext
            cleanupSources(this)
            flags = flags and RUNNING.inv()
        }
        return true
    }

    /** Attaches to upstream sources when first downstream subscriber arrives. */
    override fun subscribeNode(node: LinkNode) {
        if (targets == null) {
            flags = flags or (OUTDATED or TRACKING)
            var sourceNode = sources
            while (sourceNode != null) {
                sourceNode.source.subscribeNode(sourceNode)
                sourceNode = sourceNode.nextSource
            }
        }
        super.subscribeNode(node)
    }

    /** Detaches from upstream sources when last downstream subscriber leaves so GC can reclaim. */
    override fun unsubscribeNode(node: LinkNode) {
        if (targets == null) return
        super.unsubscribeNode(node)
        if (targets == null) {
            flags = flags and TRACKING.inv()
            var sourceNode = sources
            while (sourceNode != null) {
                sourceNode.source.unsubscribeNode(sourceNode)
                sourceNode = sourceNode.nextSource
            }
        }
    }

    /** Marks node outdated and propagates invalidation once per wave to downstream targets. */
    override fun notifyChange() {
        if ((flags and NOTIFIED) == 0) {
            flags = flags or (OUTDATED or NOTIFIED)
            var node = targets
            while (node != null) {
                node.target.notifyChange()
                node = node.nextTarget
            }
        }
    }

    override fun toString(): String = synchronized(graphLock) {
        when {
            (flags and HAS_ERROR) != 0 -> "Computed(error=$internalValue)"
            version == 0 -> "Computed(<uninitialized>)"
            else -> "Computed($internalValue)"
        }
    }
}
