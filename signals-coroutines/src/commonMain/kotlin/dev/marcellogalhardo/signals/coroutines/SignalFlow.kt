package dev.marcellogalhardo.signals.coroutines

import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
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
 * Lazily collects this [Flow] inside [scope] while the returned [Signal] has active subscribers.
 *
 * Starts collecting on the first subscriber (`0 -> 1`) and cancels collection when the last
 * subscriber leaves (`1 -> 0`), mirroring `SharingStarted.WhileSubscribed()`. Starts with
 * [initialValue] until the first emission arrives.
 */
public fun <T> Flow<T>.toSignal(
    scope: CoroutineScope,
    initialValue: T,
): Signal<T> {
    var job: Job? = null
    return signal(
        initialValue = initialValue,
        onActive = {
            // UNDISPATCHED attaches collector immediately so hot-flow emissions right after
            // subscribing are not missed.
            job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                collect { emitted -> value = emitted }
            }
        },
        onInactive = {
            job?.cancel()
            job = null
        },
    )
}

/**
 * Collects this [StateFlow] inside [scope] and exposes its state as a read-only [Signal],
 * initialized with current [StateFlow.value].
 */
public fun <T> StateFlow<T>.toSignal(scope: CoroutineScope): Signal<T> =
    toSignal(scope, value)
