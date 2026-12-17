package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal

/**
 * Remembers [MutableSignal] initialized with [initialValue] across recompositions.
 *
 * Mirrors Preact's `useSignal`.
 */
@Composable
public fun <T> rememberSignal(initialValue: T): MutableSignal<T> =
    remember { signal(initialValue) }

/**
 * Remembers lazy [computed] [Signal] across recompositions, recreating it when [keys] change.
 *
 * Mirrors Preact's `useComputed`.
 */
@Composable
public fun <T> rememberComputed(
    vararg keys: Any?,
    compute: () -> T,
): Signal<T> = remember(keys = keys) { computed(compute) }
