package dev.marcellogalhardo.signals.core

import kotlin.reflect.KProperty

/**
 * Read-only reactive cell holding value of type [T].
 *
 * Reading [value] (or delegated property) inside [computed] or [effect]
 * subscribes active computation to future changes.
 */
public interface Signal<out T> {
    /** Current value. Subscribes active [computed] or [effect] when read inside one. */
    public val value: T

    /** Reads current value without subscribing active [computed] or [effect]. */
    public fun peek(): T

    /**
     * Subscribes [listener] to value changes.
     *
     * Invokes [listener] immediately with current value, then on each subsequent change.
     * Reads inside [listener] are untracked. Call returned [AutoCloseable.close] to unsubscribe.
     */
    public fun subscribe(listener: (T) -> Unit): AutoCloseable
}

/** Enables `val current by mySignal` read delegation. */
public operator fun <T> Signal<T>.getValue(thisRef: Any?, property: KProperty<*>): T = value
