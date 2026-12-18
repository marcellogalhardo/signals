package dev.marcellogalhardo.signals.benchmarks.comparison

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State as ComposeState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
import dev.marcellogalhardo.signals.core.signal
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Scaling JVM JMH reference (1 to 1,000): `signals` vs Compose Snapshot State vs `StateFlow` (Apple Silicon, JDK 25).
 *
 * | Operation | Library | 1 | 10 | 100 | 1,000 |
 * |---|---|---:|---:|---:|---:|
 * | `fanOut` | `signals` | 10.2 ns | 70.0 ns | 832 ns | 7.99 us |
 * | `fanOut` | Compose Snapshot State | 171 ns | 761 ns | 6.60 us | 80.3 us |
 * | `fanOut` | `StateFlow` | 28.8 ns | 224 ns | 2.25 us | 29.0 us |
 * | `fanIn` | `signals` | 12.7 ns | 71.1 ns | 617 ns | 8.59 us |
 * | `fanIn` | Compose Snapshot State | 143 ns | 394 ns | 3.07 us | 56.4 us |
 * | `fanIn` | `StateFlow` | 175 ns | 201 ns | 267 ns | 1.29 us |
 * | `batchWrites` | `signals` | 14.4 ns | 45.3 ns | 344 ns | 3.36 us |
 * | `batchWrites` | Compose Snapshot State | 266 ns | 342 ns | 1.31 us | 10.7 us |
 */
@State(Scope.Benchmark)
open class ScalingComparisonBenchmark {

    @Param("1", "10", "100", "1000")
    var size: Int = 1

    private lateinit var sigFanOutSource: MutableSignal<Int>
    private lateinit var sigFanInSources: Array<MutableSignal<Int>>
    private lateinit var sigFanInSum: Signal<Int>
    private lateinit var sigBatchSource: MutableSignal<Int>

    private lateinit var cmpFanOutSource: MutableState<Int>
    private lateinit var cmpFanInSources: Array<MutableState<Int>>
    private lateinit var cmpFanInSum: ComposeState<Int>
    private lateinit var cmpBatchSource: MutableState<Int>
    private lateinit var cmpObserver: SnapshotStateObserver
    private val cmpBatchScope = Any()

    private lateinit var flowScope: CoroutineScope
    private lateinit var flowFanOutSource: MutableStateFlow<Int>
    private lateinit var flowFanInSources: Array<MutableStateFlow<Int>>
    private lateinit var flowFanInSum: StateFlow<Int>

    private val handles = ArrayList<AutoCloseable>()
    private var sink: Int = 0
    private var counter: Int = 0

    @Setup
    fun setup() {
        sigFanOutSource = signal(0)
        repeat(size) { handles.add(effect { sink += sigFanOutSource.value }) }
        sigFanInSources = Array(size) { signal(it) }
        sigFanInSum = computed {
            var sum = 0
            for (s in sigFanInSources) sum += s.value
            sum
        }
        sink = sigFanInSum.value
        sigBatchSource = signal(0)
        handles.add(effect { sink = sigBatchSource.value })

        cmpFanOutSource = mutableStateOf(0)
        cmpFanInSources = Array(size) { mutableStateOf(it) }
        cmpFanInSum = derivedStateOf {
            var sum = 0
            for (s in cmpFanInSources) sum += s.value
            sum
        }
        sink = cmpFanInSum.value
        cmpBatchSource = mutableStateOf(0)
        cmpObserver = SnapshotStateObserver { it() }
        cmpObserver.start()
        repeat(size) {
            val token = Any()
            observeComposeFanOut(token)
        }
        observeComposeBatch()

        flowScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        flowFanOutSource = MutableStateFlow(0)
        repeat(size) {
            flowScope.launch(start = CoroutineStart.UNDISPATCHED) {
                flowFanOutSource.collect { sink += it }
            }
        }
        flowFanInSources = Array(size) { MutableStateFlow(it) }
        flowFanInSum = combine(flowFanInSources.toList()) { values ->
            var sum = 0
            for (v in values) sum += v
            sum
        }.stateIn(flowScope, SharingStarted.Eagerly, 0)
        sink = flowFanInSum.value
    }

    private val onComposeFanOutChanged: (Any) -> Unit = { token -> observeComposeFanOut(token) }
    private val onComposeBatchChanged: (Any) -> Unit = { observeComposeBatch() }

    private fun observeComposeFanOut(token: Any) {
        cmpObserver.observeReads(token, onComposeFanOutChanged) {
            sink += cmpFanOutSource.value
        }
    }

    private fun observeComposeBatch() {
        cmpObserver.observeReads(cmpBatchScope, onComposeBatchChanged) {
            sink = cmpBatchSource.value
        }
    }

    @TearDown
    fun tearDown() {
        for (h in handles) h.close()
        handles.clear()
        cmpObserver.stop()
        cmpObserver.clear()
        flowScope.cancel()
    }

    @Benchmark fun signals_fanOut(): Int {
        counter++
        sigFanOutSource.value = counter
        return sink
    }

    @Benchmark fun compose_fanOut(): Int {
        counter++
        cmpFanOutSource.value = counter
        Snapshot.sendApplyNotifications()
        return sink
    }

    @Benchmark fun stateFlow_fanOut(): Int {
        counter++
        flowFanOutSource.value = counter
        return sink
    }

    @Benchmark fun signals_fanIn(): Int {
        counter++
        sigFanInSources[counter % size].value = counter
        return sigFanInSum.value
    }

    @Benchmark fun compose_fanIn(): Int {
        counter++
        cmpFanInSources[counter % size].value = counter
        return cmpFanInSum.value
    }

    @Benchmark fun stateFlow_fanIn(): Int {
        counter++
        flowFanInSources[counter % size].value = counter
        return flowFanInSum.value
    }

    @Benchmark fun signals_batchWrites(): Int {
        batch {
            repeat(size) {
                counter++
                sigBatchSource.value = counter
            }
        }
        return sink
    }

    @Benchmark fun compose_batchWrites(): Int {
        Snapshot.withMutableSnapshot {
            repeat(size) {
                counter++
                cmpBatchSource.value = counter
            }
        }
        return sink
    }
}
