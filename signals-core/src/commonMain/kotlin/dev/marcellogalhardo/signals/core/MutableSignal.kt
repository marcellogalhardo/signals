package dev.marcellogalhardo.signals.core

import kotlinx.atomicfu.locks.synchronized

import kotlin.reflect.KProperty

/**
 * Mutable reactive cell holding value of type [T].
 *
 * Writing value equal (`==`) to current value is no-op and does not notify dependents.
 */
public interface MutableSignal<T> : Signal<T> {
    /** Current value. Setting new value notifies downstream [computed] and [effect] nodes. */
    public override var value: T

    /** Atomically transforms current value with [transform] without tracking read. */
    public fun update(transform: (T) -> T) {
        value = transform(peek())
    }
}

/** Enables `var current by mySignal` write delegation. */
public operator fun <T> MutableSignal<T>.setValue(
    thisRef: Any?,
    property: KProperty<*>,
    value: T,
) {
    this.value = value
}

/**
 * Creates [MutableSignal] initialized with [initialValue].
 */
public fun <T> signal(initialValue: T): MutableSignal<T> =
    SignalImpl(initialValue, noOpCallback(), noOpCallback())

/**
 * Creates [MutableSignal] initialized with [initialValue].
 *
 * [onActive] runs when subscribers transition from `0` to `1`, and [onInactive] runs when
 * subscribers transition from `1` to `0`. Both callbacks run untracked and outside graph locks.
 */
public fun <T> signal(
    initialValue: T,
    onActive: MutableSignal<T>.() -> Unit = noOpCallback(),
    onInactive: MutableSignal<T>.() -> Unit = noOpCallback(),
): MutableSignal<T> = SignalImpl(initialValue, onActive, onInactive)

/** Default [MutableSignal] implementation backed by [SignalNode] version tracking. */
private class SignalImpl<T>(
    private var internalValue: T,
    private val onActive: MutableSignal<T>.() -> Unit,
    private val onInactive: MutableSignal<T>.() -> Unit,
) : SignalNode(), MutableSignal<T> {

    override val hasLifecycleCallbacks: Boolean =
        !isNoOpCallback(onActive) || !isNoOpCallback(onInactive)

    override fun fireLifecycle(active: Boolean) {
        if (active) {
            onActive()
        } else {
            onInactive()
        }
    }

    override var value: T
        get() = withGraphLock {
            // Link active computed or effect to this source and snapshot current version.
            val node = addDependency(this)
            if (node != null) {
                node.version = version
            }
            internalValue
        }
        set(newValue) = withGraphLock {
            // Skip notification when structural value is unchanged.
            if (newValue == internalValue) return@withGraphLock
            internalValue = newValue
            version++
            globalVersion++

            startBatch()
            try {
                var node = targets
                while (node != null) {
                    node.target.notifyChange()
                    node = node.nextTarget
                }
            } finally {
                endBatch()
            }
        }

    override fun peek(): T = synchronized(graphLock) { internalValue }

    override fun update(transform: (T) -> T) = withGraphLock {
        value = transform(internalValue)
    }

    override fun subscribe(listener: (T) -> Unit): AutoCloseable =
        subscribeSignal(this, listener)

    override fun toString(): String = synchronized(graphLock) { "Signal($internalValue)" }
}
