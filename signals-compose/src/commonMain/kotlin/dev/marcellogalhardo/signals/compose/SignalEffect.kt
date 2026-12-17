package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import dev.marcellogalhardo.signals.core.EffectScope
import dev.marcellogalhardo.signals.core.effect

/**
 * Runs reactive [effect] tied to composition lifecycle.
 *
 * Starts when entering composition and disposes automatically (running [EffectScope.onDispose]
 * callbacks) when leaving composition. Mirrors Preact's `useSignalEffect`.
 */
@Composable
public fun SignalEffect(
    block: EffectScope.() -> Unit,
) {
    val currentBlock by rememberUpdatedState(block)
    DisposableEffect(Unit) {
        val cleanup = effect { currentBlock() }
        onDispose { cleanup.dispose() }
    }
}

/**
 * Runs reactive [effect] tied to composition lifecycle, restarting if [key1] changes.
 */
@Composable
public fun SignalEffect(
    key1: Any?,
    block: EffectScope.() -> Unit,
) {
    val currentBlock by rememberUpdatedState(block)
    DisposableEffect(key1) {
        val cleanup = effect { currentBlock() }
        onDispose { cleanup.dispose() }
    }
}

/**
 * Runs reactive [effect] tied to composition lifecycle, restarting if [key1] or [key2] changes.
 */
@Composable
public fun SignalEffect(
    key1: Any?,
    key2: Any?,
    block: EffectScope.() -> Unit,
) {
    val currentBlock by rememberUpdatedState(block)
    DisposableEffect(key1, key2) {
        val cleanup = effect { currentBlock() }
        onDispose { cleanup.dispose() }
    }
}

/**
 * Runs reactive [effect] tied to composition lifecycle, restarting if [key1], [key2], or [key3] changes.
 */
@Composable
public fun SignalEffect(
    key1: Any?,
    key2: Any?,
    key3: Any?,
    block: EffectScope.() -> Unit,
) {
    val currentBlock by rememberUpdatedState(block)
    DisposableEffect(key1, key2, key3) {
        val cleanup = effect { currentBlock() }
        onDispose { cleanup.dispose() }
    }
}

/**
 * Runs reactive [effect] tied to composition lifecycle, restarting if any of [keys] changes.
 */
@Composable
public fun SignalEffect(
    vararg keys: Any?,
    block: EffectScope.() -> Unit,
) {
    val currentBlock by rememberUpdatedState(block)
    DisposableEffect(keys = keys) {
        val cleanup = effect { currentBlock() }
        onDispose { cleanup.dispose() }
    }
}
