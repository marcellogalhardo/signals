package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.retain.retain
import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal

/**
 * Retains [MutableSignal] initialized lazily by [calculation] across recompositions and
 * retention lifecycles (such as configuration changes).
 */
@Composable
public fun <T> retainSignal(
    calculation: () -> T,
): MutableSignal<T> = retain { signal(calculation()) }

/**
 * Retains [MutableSignal] initialized lazily by [calculation], recreating it when [key1] changes.
 */
@Composable
public fun <T> retainSignal(
    key1: Any?,
    calculation: () -> T,
): MutableSignal<T> = retain(key1) { signal(calculation()) }

/**
 * Retains [MutableSignal] initialized lazily by [calculation], recreating it when [key1] or [key2] changes.
 */
@Composable
public fun <T> retainSignal(
    key1: Any?,
    key2: Any?,
    calculation: () -> T,
): MutableSignal<T> = retain(key1, key2) { signal(calculation()) }

/**
 * Retains [MutableSignal] initialized lazily by [calculation], recreating it when [key1], [key2], or [key3] changes.
 */
@Composable
public fun <T> retainSignal(
    key1: Any?,
    key2: Any?,
    key3: Any?,
    calculation: () -> T,
): MutableSignal<T> = retain(key1, key2, key3) { signal(calculation()) }

/**
 * Retains [MutableSignal] initialized lazily by [calculation], recreating it when any of [keys] changes.
 */
@Composable
public fun <T> retainSignal(
    vararg keys: Any?,
    calculation: () -> T,
): MutableSignal<T> = retain(keys = keys) { signal(calculation()) }

/**
 * Retains lazy [computed] [Signal] across recompositions and retention lifecycles.
 */
@Composable
public fun <T> retainComputed(
    compute: () -> T,
): Signal<T> = retain { computed(compute) }

/**
 * Retains lazy [computed] [Signal], recreating it when [key1] changes.
 */
@Composable
public fun <T> retainComputed(
    key1: Any?,
    compute: () -> T,
): Signal<T> = retain(key1) { computed(compute) }

/**
 * Retains lazy [computed] [Signal], recreating it when [key1] or [key2] changes.
 */
@Composable
public fun <T> retainComputed(
    key1: Any?,
    key2: Any?,
    compute: () -> T,
): Signal<T> = retain(key1, key2) { computed(compute) }

/**
 * Retains lazy [computed] [Signal], recreating it when [key1], [key2], or [key3] changes.
 */
@Composable
public fun <T> retainComputed(
    key1: Any?,
    key2: Any?,
    key3: Any?,
    compute: () -> T,
): Signal<T> = retain(key1, key2, key3) { computed(compute) }

/**
 * Retains lazy [computed] [Signal], recreating it when any of [keys] changes.
 */
@Composable
public fun <T> retainComputed(
    vararg keys: Any?,
    compute: () -> T,
): Signal<T> = retain(keys = keys) { computed(compute) }
