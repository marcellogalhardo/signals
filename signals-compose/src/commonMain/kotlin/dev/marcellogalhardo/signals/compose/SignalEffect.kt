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
 * Starts when entering composition, restarts if [keys] change, and disposes automatically
 * (running [EffectScope.onDispose] callbacks) when leaving composition.
 * Mirrors Preact's `useSignalEffect`.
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
