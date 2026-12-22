package dev.marcellogalhardo.signals.coroutines

import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
import dev.marcellogalhardo.signals.core.getValue
import dev.marcellogalhardo.signals.core.setValue
import dev.marcellogalhardo.signals.core.signal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SignalFlowTest {

    @Test
    fun `asFlow emits initial value and subsequent updates`() = runTest {
        val count = signal(1)
        val collected = mutableListOf<Int>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            count.asFlow().collect { collected.add(it) }
        }

        assertEquals(listOf(1), collected)

        count.value = 2
        count.value = 3
        assertEquals(listOf(1, 2, 3), collected)

        job.cancel()
    }

    @Test
    fun `asFlow skips equal writes and respects batching`() = runTest {
        val first = signal("Ada")
        val last = signal("Lovelace")
        val fullName = computed { "${first.value} ${last.value}" }
        val collected = mutableListOf<String>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            fullName.asFlow().collect { collected.add(it) }
        }

        first.value = "Ada"
        batch {
            first.value = "Grace"
            last.value = "Hopper"
        }

        assertEquals(listOf("Ada Lovelace", "Grace Hopper"), collected)
        job.cancel()
    }

    @Test
    fun `asFlow closes subscription when collector cancels`() = runTest {
        val source = signal(1)
        var computeRuns = 0
        val derived = computed {
            computeRuns++
            source.value * 2
        }

        val firstValue = derived.asFlow().first()
        assertEquals(2, firstValue)
        assertEquals(1, computeRuns)

        // Collector cancelled: further writes must not eagerly recompute lazy derived signal.
        source.value = 10
        assertEquals(1, computeRuns)
    }

    @Test
    fun `asFlow conflates rapid bursts while collector is busy`() = runTest {
        val count = signal(0)
        val collected = mutableListOf<Int>()
        val gate = CompletableDeferred<Unit>()

        val job = launch {
            count.asFlow().take(2).collect { value ->
                collected.add(value)
                if (value == 0) gate.await()
            }
        }
        // Let callbackFlow deliver initial 0 and pause inside collector.
        runCurrent()
        assertEquals(listOf(0), collected)

        // Rapid burst while collector is suspended conflates to latest value (5).
        count.value = 1
        count.value = 2
        count.value = 5
        val _ = gate.complete(Unit)
        job.join()

        assertEquals(listOf(0, 5), collected)
    }

    @Test
    fun `toSignal mirrors Flow emissions and stops when scope cancels`() = runTest {
        val flow = MutableSharedFlow<Int>()
        val scope = backgroundScope
        val sig = flow.toSignal(scope, initialValue = 0)
        val handle = sig.subscribe {}

        assertEquals(0, sig.value)

        flow.emit(4)
        runCurrent()
        assertEquals(4, sig.value)

        flow.emit(9)
        runCurrent()
        assertEquals(9, sig.value)

        scope.cancel()
        assertEquals(9, sig.value)
        handle.close()
    }

    @Test
    fun `toSignal collects lazily onActive and cancels onInactive`() = runTest {
        val flow = MutableSharedFlow<Int>()
        val sig = flow.toSignal(backgroundScope, initialValue = 0)

        // No active subscribers -> upstream flow is not collected yet.
        assertEquals(0, flow.subscriptionCount.value)
        assertEquals(0, sig.value)

        val d1 = sig.subscribe {}
        assertEquals(1, flow.subscriptionCount.value)

        // Second subscriber reuses the same upstream collector.
        val d2 = sig.subscribe {}
        assertEquals(1, flow.subscriptionCount.value)

        flow.emit(7)
        runCurrent()
        assertEquals(7, sig.value)

        // Closing one subscriber keeps collector alive.
        d1.close()
        assertEquals(1, flow.subscriptionCount.value)

        // Closing last subscriber cancels upstream collector.
        d2.close()
        runCurrent()
        assertEquals(0, flow.subscriptionCount.value)

        // Re-subscribing starts collecting again.
        val d3 = sig.subscribe {}
        assertEquals(1, flow.subscriptionCount.value)
        flow.emit(12)
        runCurrent()
        assertEquals(12, sig.value)

        d3.close()
        runCurrent()
        assertEquals(0, flow.subscriptionCount.value)
    }

    @Test
    fun `StateFlow toSignal mirrors initial value and drives computed and effect`() = runTest {
        val stateFlow = MutableStateFlow(2)
        val sig = stateFlow.toSignal(backgroundScope)
        val doubled = computed { sig.value * 2 }
        val observed = mutableListOf<Int>()

        val handle = effect { observed.add(doubled.value) }
        assertEquals(listOf(4), observed)

        stateFlow.value = 5
        runCurrent()
        assertEquals(listOf(4, 10), observed)

        handle.close()
    }

    @Test
    fun `signalFlow tracks delegated signals batches writes and cleans up on cancel`() = runTest {
        class Store {
            var first by signal("Ada")
            var last by signal("Lovelace")
            var active by signal(true)
        }

        val store = Store()
        var evals = 0
        val collected = mutableListOf<String>()

        val flow = signalFlow {
            evals++
            if (store.active) "${store.first} ${store.last}" else "inactive"
        }

        // Cold: nothing runs before collection starts.
        assertEquals(0, evals)

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            flow.collect { collected.add(it) }
        }
        assertEquals(listOf("Ada Lovelace"), collected)

        batch {
            store.first = "Grace"
            store.last = "Hopper"
        }
        assertEquals(listOf("Ada Lovelace", "Grace Hopper"), collected)

        // Switching branch detaches first/last so writing them does not emit.
        store.active = false
        val evalsAfterDeactivate = evals
        store.first = "Ignored"
        assertEquals(evalsAfterDeactivate, evals)
        assertEquals(listOf("Ada Lovelace", "Grace Hopper", "inactive"), collected)

        // Cancelling collector stops tracking.
        job.cancel()
        store.active = true
        assertEquals(evalsAfterDeactivate, evals)
    }
}
