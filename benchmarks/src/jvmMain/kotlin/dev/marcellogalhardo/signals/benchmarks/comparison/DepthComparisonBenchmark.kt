package dev.marcellogalhardo.signals.benchmarks.comparison

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State as ComposeState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Graph depth JVM JMH reference (1 to 100): `signals` vs Compose Snapshot State vs `StateFlow` (Apple Silicon, JDK 25).
 *
 * | Operation | Library | 1 | 10 | 50 | 100 |
 * |---|---|---:|---:|---:|---:|
 * | `deepChain` | `signals` | 12.0 ns | 178 ns | 593 ns | 1.15 us |
 * | `deepChain` | Compose Snapshot State | 104 ns | 2.42 us | 49.6 us | 189 us |
 * | `deepChain` | `StateFlow` | 33.9 ns | 358 ns | 1.52 us | 3.35 us |
 * | `stackedDiamonds` | `signals` | 67.6 ns | 566 ns | 1.98 us | 2.98 us |
 * | `stackedDiamonds` | Compose Snapshot State | 402 ns | 41.2 us | 2.94 ms | 21.0 ms |
 */
@State(Scope.Benchmark)
open class DepthComparisonBenchmark {

    @Param("1", "10", "50", "100")
    var depth: Int = 1

    private lateinit var sigChainRoot: MutableSignal<Int>
    private lateinit var sigChainLeaf: Signal<Int>
    private lateinit var sigDiamondRoot: MutableSignal<Int>
    private lateinit var sigDiamondLeaf: Signal<Int>

    private lateinit var cmpChainRoot: MutableState<Int>
    private lateinit var cmpChainLeaf: ComposeState<Int>
    private lateinit var cmpDiamondRoot: MutableState<Int>
    private lateinit var cmpDiamondLeaf: ComposeState<Int>

    private lateinit var flowScope: CoroutineScope
    private lateinit var flowChainRoot: MutableStateFlow<Int>
    private lateinit var flowChainLeaf: StateFlow<Int>

    private var counter: Int = 0

    @Setup
    fun setup() {
        sigChainRoot = signal(0)
        var sChain: Signal<Int> = sigChainRoot
        repeat(depth) {
            val prev = sChain
            sChain = computed { prev.value + 1 }
        }
        sigChainLeaf = sChain

        sigDiamondRoot = signal(1)
        var sStacked: Signal<Int> = sigDiamondRoot
        repeat(depth) {
            val prev = sStacked
            val l = computed { prev.value + 1 }
            val r = computed { prev.value + 2 }
            sStacked = computed { l.value + r.value }
        }
        sigDiamondLeaf = sStacked

        cmpChainRoot = mutableStateOf(0)
        var cChain: ComposeState<Int> = cmpChainRoot
        repeat(depth) {
            val prev = cChain
            cChain = derivedStateOf { prev.value + 1 }
        }
        cmpChainLeaf = cChain

        cmpDiamondRoot = mutableStateOf(1)
        var cStacked: ComposeState<Int> = cmpDiamondRoot
        repeat(depth) {
            val prev = cStacked
            val l = derivedStateOf { prev.value + 1 }
            val r = derivedStateOf { prev.value + 2 }
            cStacked = derivedStateOf { l.value + r.value }
        }
        cmpDiamondLeaf = cStacked

        flowScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        flowChainRoot = MutableStateFlow(0)
        var fChain: StateFlow<Int> = flowChainRoot
        repeat(depth) {
            val prev = fChain
            fChain = prev.map { it + 1 }.stateIn(flowScope, SharingStarted.Eagerly, it + 1)
        }
        flowChainLeaf = fChain
    }

    @TearDown
    fun tearDown() {
        flowScope.cancel()
    }

    @Benchmark fun signals_deepChain(): Int {
        counter++
        sigChainRoot.value = counter
        return sigChainLeaf.value
    }

    @Benchmark fun compose_deepChain(): Int {
        counter++
        cmpChainRoot.value = counter
        return cmpChainLeaf.value
    }

    @Benchmark fun stateFlow_deepChain(): Int {
        counter++
        flowChainRoot.value = counter
        return flowChainLeaf.value
    }

    @Benchmark fun signals_stackedDiamonds(): Int {
        counter++
        sigDiamondRoot.value = counter
        return sigDiamondLeaf.value
    }

    @Benchmark fun compose_stackedDiamonds(): Int {
        counter++
        cmpDiamondRoot.value = counter
        return cmpDiamondLeaf.value
    }
}
