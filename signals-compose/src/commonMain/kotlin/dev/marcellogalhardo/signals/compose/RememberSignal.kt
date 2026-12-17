package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal

/**
 * Remembers [MutableSignal] initialized lazily by [calculation] across recompositions.
 *
 * Evaluates [calculation] only on first composition, avoiding allocations during recomposition.
 * Mirrors Preact's `useSignal`.
 */
@Composable
public fun <T> rememberSignal(
    calculation: () -> T,
): MutableSignal<T> = remember { signal(calculation()) }

/**
 * Remembers [MutableSignal] initialized lazily by [calculation], recreating it when [key1] changes.
 */
@Composable
public fun <T> rememberSignal(
    key1: Any?,
    calculation: () -> T,
): MutableSignal<T> = remember(key1) { signal(calculation()) }

/**
 * Remembers [MutableSignal] initialized lazily by [calculation], recreating it when [key1] or [key2] changes.
 */
@Composable
public fun <T> rememberSignal(
    key1: Any?,
    key2: Any?,
    calculation: () -> T,
): MutableSignal<T> = remember(key1, key2) { signal(calculation()) }

/**
 * Remembers [MutableSignal] initialized lazily by [calculation], recreating it when [key1], [key2], or [key3] changes.
 */
@Composable
public fun <T> rememberSignal(
    key1: Any?,
    key2: Any?,
    key3: Any?,
    calculation: () -> T,
): MutableSignal<T> = remember(key1, key2, key3) { signal(calculation()) }

/**
 * Remembers [MutableSignal] initialized lazily by [calculation], recreating it when any of [keys] changes.
 */
@Composable
public fun <T> rememberSignal(
    vararg keys: Any?,
    calculation: () -> T,
): MutableSignal<T> = remember(keys = keys) { signal(calculation()) }

/**
 * Remembers lazy [computed] [Signal] across recompositions.
 *
 * Mirrors Preact's `useComputed`.
 */
@Composable
public fun <T> rememberComputed(
    compute: () -> T,
): Signal<T> = remember { computed(compute) }

/**
 * Remembers lazy [computed] [Signal] across recompositions, recreating it when [key1] changes.
 */
@Composable
public fun <T> rememberComputed(
    key1: Any?,
    compute: () -> T,
): Signal<T> = remember(key1) { computed(compute) }

/**
 * Remembers lazy [computed] [Signal] across recompositions, recreating it when [key1] or [key2] changes.
 */
@Composable
public fun <T> rememberComputed(
    key1: Any?,
    key2: Any?,
    compute: () -> T,
): Signal<T> = remember(key1, key2) { computed(compute) }

/**
 * Remembers lazy [computed] [Signal] across recompositions, recreating it when [key1], [key2], or [key3] changes.
 */
@Composable
public fun <T> rememberComputed(
    key1: Any?,
    key2: Any?,
    key3: Any?,
    compute: () -> T,
): Signal<T> = remember(key1, key2, key3) { computed(compute) }

/**
 * Remembers lazy [computed] [Signal] across recompositions, recreating it when any of [keys] changes.
 */
@Composable
public fun <T> rememberComputed(
    vararg keys: Any?,
    compute: () -> T,
): Signal<T> = remember(keys = keys) { computed(compute) }
