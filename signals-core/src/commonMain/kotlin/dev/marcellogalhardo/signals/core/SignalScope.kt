package dev.marcellogalhardo.signals.core

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Owns a group of [effect]s and other [AutoCloseable] resources and disposes them together.
 *
 * Designed for model classes and nested scopes: register child models, subscriptions, or effects
 * via [addCloseable] / [effect], and call [close] once to tear everything down in reverse
 * registration order (LIFO).
 */
public class SignalScope() : AutoCloseable {

    private val lock = SynchronizedObject()
    // LinkedHashSet preserves LIFO insertion order while deduplicating repeat registrations.
    private val closeables = LinkedHashSet<AutoCloseable>()
    private var closed: Boolean = false

    /**
     * Creates a [SignalScope] and registers [closeable1] without allocating a vararg array.
     */
    public constructor(closeable1: AutoCloseable) : this() {
        addCloseable(closeable1)
    }

    /**
     * Creates a [SignalScope] and registers [closeable1] and [closeable2] without allocating a
     * vararg array.
     */
    public constructor(closeable1: AutoCloseable, closeable2: AutoCloseable) : this() {
        addCloseable(closeable1)
        addCloseable(closeable2)
    }

    /**
     * Creates a [SignalScope] and registers [closeable1], [closeable2], and [closeable3] without
     * allocating a vararg array.
     */
    public constructor(
        closeable1: AutoCloseable,
        closeable2: AutoCloseable,
        closeable3: AutoCloseable,
    ) : this() {
        addCloseable(closeable1)
        addCloseable(closeable2)
        addCloseable(closeable3)
    }

    /**
     * Creates a [SignalScope] and immediately registers [closeables] in the given order.
     *
     * Useful for linking child scopes or models at construction time:
     * `val parent = SignalScope(childA, childB)`.
     */
    public constructor(vararg closeables: AutoCloseable) : this() {
        for (closeable in closeables) {
            addCloseable(closeable)
        }
    }

    /** `true` once [close] has been called. */
    public val isClosed: Boolean
        get() = synchronized(lock) { closed }

    /**
     * Registers [closeable] to be closed when this scope closes, and returns it.
     *
     * If this scope is already closed, [closeable] is closed immediately.
     */
    @IgnorableReturnValue
    public fun <T : AutoCloseable> addCloseable(closeable: T): T {
        val shouldCloseNow = synchronized(lock) {
            if (closed) {
                true
            } else {
                closeables.add(closeable)
                false
            }
        }
        if (shouldCloseNow) {
            closeable.close()
        }
        return closeable
    }

    /**
     * Creates an [effect] owned by this scope and returns its handle.
     *
     * If this scope is already closed, [block] is not executed and a no-op [AutoCloseable] is
     * returned.
     */
    @IgnorableReturnValue
    public fun effect(block: EffectScope.() -> Unit): AutoCloseable {
        if (isClosed) return ClosedHandle
        return addCloseable(dev.marcellogalhardo.signals.core.effect(block))
    }

    /**
     * Marks this scope closed and closes all registered resources in reverse registration order
     * (LIFO). Subsequent calls are no-ops.
     *
     * If a resource throws while closing, remaining resources still close and the first failure
     * is rethrown.
     */
    public override fun close() {
        val snapshot = synchronized(lock) {
            if (closed) return
            closed = true
            val copy = closeables.toList()
            closeables.clear()
            copy
        }

        var firstError: Throwable? = null
        // Close outside lock in LIFO order so nested resources release before outer ones.
        for (i in snapshot.lastIndex downTo 0) {
            try {
                snapshot[i].close()
            } catch (err: Throwable) {
                if (firstError == null) {
                    firstError = err
                }
            }
        }
        if (firstError != null) {
            throw firstError
        }
    }

    private companion object {
        val ClosedHandle = AutoCloseable {}
    }
}
