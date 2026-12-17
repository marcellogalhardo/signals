package dev.marcellogalhardo.signals.coroutines

import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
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

        assertEquals(0, sig.value)

        flow.emit(4)
        runCurrent()
        assertEquals(4, sig.value)

        flow.emit(9)
        runCurrent()
        assertEquals(9, sig.value)

        scope.cancel()
        assertEquals(9, sig.value)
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
}
