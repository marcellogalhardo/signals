package dev.marcellogalhardo.signals.coroutines

import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/**
 * Exposes this [Signal] as a cold, conflated [Flow].
 *
 * Emits current value upon collection, then re-emits whenever signal changes.
 * Closes underlying subscription automatically when collector cancels.
 */
public fun <T> Signal<T>.asFlow(): Flow<T> = callbackFlow {
    val handle = subscribe { value ->
        // Conflated channel never blocks; drop intermediate values if collector lags.
        val _ = trySend(value)
    }
    awaitClose { handle.close() }
}.conflate()

/**
 * Exposes the result of [calculation] as a cold, conflated [Flow] that re-emits whenever any
 * [Signal] read inside [calculation] changes.
 *
 * Tracks delegated `by signal(...)` and `by computed { ... }` reads via [computed], skips equal
 * results, and closes its subscription automatically when the collector cancels.
 */
public fun <T> signalFlow(calculation: () -> T): Flow<T> =
    computed(calculation).asFlow()

/**
 * Collects this [Flow] inside [scope] and exposes emissions as a read-only [Signal].
 *
 * Starts with [initialValue] until first emission arrives. Stops collecting when [scope] cancels.
 */
public fun <T> Flow<T>.toSignal(
    scope: CoroutineScope,
    initialValue: T,
): Signal<T> {
    val target = signal(initialValue)
    // UNDISPATCHED attaches collector immediately so hot-flow emissions right after toSignal are not missed.
    val _ = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        collect { value ->
            target.value = value
        }
    }
    return target
}

/**
 * Collects this [StateFlow] inside [scope] and exposes its state as a read-only [Signal],
 * initialized with current [StateFlow.value].
 */
public fun <T> StateFlow<T>.toSignal(scope: CoroutineScope): Signal<T> =
    toSignal(scope, value)
