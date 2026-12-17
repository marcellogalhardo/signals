package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed

/**
 * Subscribes to this [Signal] and exposes its value as Compose [State].
 *
 * Updates trigger recomposition only for scopes reading returned [State.value].
 * Unsubscribes automatically when composable leaves composition or signal instance changes.
 */
@Composable
public fun <T> Signal<T>.subscribeAsState(): State<T> {
    // peek() avoids leaking signal dependency if called inside an outer signal computation.
    val state = remember(this) { mutableStateOf(peek()) }
    DisposableEffect(this) {
        val cleanup = subscribe { state.value = it }
        onDispose { cleanup.dispose() }
    }
    return state
}

/**
 * Subscribes to slice selected by [selector] from this [Signal] as Compose [State].
 *
 * Memoizes selected value via [computed], so recomposition skips when unrelated fields change.
 */
@Composable
public fun <T, R> Signal<T>.subscribeAsState(selector: (T) -> R): State<R> {
    val currentSelector by rememberUpdatedState(selector)
    val derived = remember(this) { computed { currentSelector(this@subscribeAsState.value) } }
    return derived.subscribeAsState()
}
