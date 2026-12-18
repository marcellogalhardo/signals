package dev.marcellogalhardo.signals.benchmarks.comparison

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State as ComposeState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
import dev.marcellogalhardo.signals.core.signal
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Primitives JVM JMH reference: `signals` vs Compose Snapshot State vs Kotlinx Coroutines `StateFlow` (Apple Silicon, JDK 25).
 *
 * | Operation | `signals` | Compose Snapshot State | `StateFlow` (Unconfined) |
 * |---|---:|---:|---:|
 * | `read` | 3.33 ns | 2.13 ns | 0.68 ns |
 * | `writeSameValue` | 3.60 ns | 2.37 ns | 3.63 ns |
 * | `write` | 4.21 ns | 9.94 ns | 6.35 ns |
 * | `effectNotification` | 11.2 ns | 219 ns | 28.1 ns |
 * | `diamond` | 66.3 ns | 454 ns | 445 ns |
 * | `dynamicBranchSwitch` | 36.3 ns | 433 ns | 760 ns |
 */
@OptIn(ExperimentalCoroutinesApi::class)
@State(Scope.Benchmark)
open class PrimitivesComparisonBenchmark {

    private lateinit var sigSource: MutableSignal<Int>
    private lateinit var sigEffectSource: MutableSignal<Int>
    private lateinit var sigDiamondRoot: MutableSignal<Int>
    private lateinit var sigDiamondLeaf: Signal<Int>
    private lateinit var sigBranchToggle: MutableSignal<Boolean>
    private lateinit var sigBranchA: MutableSignal<Int>
    private lateinit var sigBranchB: MutableSignal<Int>
    private lateinit var sigBranchSelected: Signal<Int>

    private lateinit var cmpSource: MutableState<Int>
    private lateinit var cmpEffectSource: MutableState<Int>
    private lateinit var cmpObserver: SnapshotStateObserver
    private lateinit var cmpDiamondRoot: MutableState<Int>
    private lateinit var cmpDiamondLeaf: ComposeState<Int>
    private lateinit var cmpBranchToggle: MutableState<Boolean>
    private lateinit var cmpBranchA: MutableState<Int>
    private lateinit var cmpBranchB: MutableState<Int>
    private lateinit var cmpBranchSelected: ComposeState<Int>
    private val cmpEffectScope = Any()
    private val cmpBranchScope = Any()

    private lateinit var flowScope: CoroutineScope
    private lateinit var flowSource: MutableStateFlow<Int>
    private lateinit var flowEffectSource: MutableStateFlow<Int>
    private lateinit var flowDiamondRoot: MutableStateFlow<Int>
    private lateinit var flowDiamondLeaf: StateFlow<Int>
    private lateinit var flowBranchToggle: MutableStateFlow<Boolean>
    private lateinit var flowBranchA: MutableStateFlow<Int>
    private lateinit var flowBranchB: MutableStateFlow<Int>
    private lateinit var flowBranchSelected: StateFlow<Int>

    private val handles = ArrayList<AutoCloseable>()
    private var sink: Int = 0
    private var counter: Int = 0

    @Setup
    fun setup() {
        sigSource = signal(0)
        sigEffectSource = signal(0)
        handles.add(effect { sink = sigEffectSource.value })
        sigDiamondRoot = signal(1)
        val sL = computed { sigDiamondRoot.value * 2 }
        val sR = computed { sigDiamondRoot.value * 3 }
        sigDiamondLeaf = computed { sL.value + sR.value }
        sigBranchToggle = signal(false)
        sigBranchA = signal(1)
        sigBranchB = signal(2)
        sigBranchSelected = computed { if (sigBranchToggle.value) sigBranchA.value else sigBranchB.value }
        handles.add(effect { sink = sigBranchSelected.value })

        cmpSource = mutableStateOf(0)
        cmpEffectSource = mutableStateOf(0)
        cmpDiamondRoot = mutableStateOf(1)
        val cL = derivedStateOf { cmpDiamondRoot.value * 2 }
        val cR = derivedStateOf { cmpDiamondRoot.value * 3 }
        cmpDiamondLeaf = derivedStateOf { cL.value + cR.value }
        cmpBranchToggle = mutableStateOf(false)
        cmpBranchA = mutableStateOf(1)
        cmpBranchB = mutableStateOf(2)
        cmpBranchSelected = derivedStateOf { if (cmpBranchToggle.value) cmpBranchA.value else cmpBranchB.value }
        cmpObserver = SnapshotStateObserver { it() }
        cmpObserver.start()
        observeComposeEffect()
        observeComposeBranch()

        flowScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        flowSource = MutableStateFlow(0)
        flowEffectSource = MutableStateFlow(0)
        flowScope.launch(start = CoroutineStart.UNDISPATCHED) {
            flowEffectSource.collect { sink = it }
        }
        flowDiamondRoot = MutableStateFlow(1)
        val fL = flowDiamondRoot.map { it * 2 }.stateIn(flowScope, SharingStarted.Eagerly, 2)
        val fR = flowDiamondRoot.map { it * 3 }.stateIn(flowScope, SharingStarted.Eagerly, 3)
        flowDiamondLeaf = combine(fL, fR) { l, r -> l + r }.stateIn(flowScope, SharingStarted.Eagerly, 5)
        flowBranchToggle = MutableStateFlow(false)
        flowBranchA = MutableStateFlow(1)
        flowBranchB = MutableStateFlow(2)
        flowBranchSelected = flowBranchToggle.flatMapLatest { if (it) flowBranchA else flowBranchB }
            .stateIn(flowScope, SharingStarted.Eagerly, 2)
        flowScope.launch(start = CoroutineStart.UNDISPATCHED) {
            flowBranchSelected.collect { sink = it }
        }
    }

    private val onComposeEffectChanged: (Any) -> Unit = { observeComposeEffect() }
    private val onComposeBranchChanged: (Any) -> Unit = { observeComposeBranch() }

    private fun observeComposeEffect() {
        cmpObserver.observeReads(cmpEffectScope, onComposeEffectChanged) {
            sink = cmpEffectSource.value
        }
    }

    private fun observeComposeBranch() {
        cmpObserver.observeReads(cmpBranchScope, onComposeBranchChanged) {
            sink = cmpBranchSelected.value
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

    @Benchmark fun signals_read(): Int = sigSource.value
    @Benchmark fun compose_read(): Int = cmpSource.value
    @Benchmark fun stateFlow_read(): Int = flowSource.value

    @Benchmark fun signals_writeSameValue(): Int { sigSource.value = 0; return 0 }
    @Benchmark fun compose_writeSameValue(): Int { cmpSource.value = 0; return 0 }
    @Benchmark fun stateFlow_writeSameValue(): Int { flowSource.value = 0; return 0 }

    @Benchmark fun signals_write(): Int { counter++; sigSource.value = counter; return counter }
    @Benchmark fun compose_write(): Int { counter++; cmpSource.value = counter; return counter }
    @Benchmark fun stateFlow_write(): Int { counter++; flowSource.value = counter; return counter }

    @Benchmark fun signals_effectNotification(): Int {
        counter++
        sigEffectSource.value = counter
        return sink
    }

    @Benchmark fun compose_effectNotification(): Int {
        counter++
        cmpEffectSource.value = counter
        Snapshot.sendApplyNotifications()
        return sink
    }

    @Benchmark fun stateFlow_effectNotification(): Int {
        counter++
        flowEffectSource.value = counter
        return sink
    }

    @Benchmark fun signals_diamond(): Int {
        counter++
        sigDiamondRoot.value = counter
        return sigDiamondLeaf.value
    }

    @Benchmark fun compose_diamond(): Int {
        counter++
        cmpDiamondRoot.value = counter
        return cmpDiamondLeaf.value
    }

    @Benchmark fun stateFlow_diamond(): Int {
        counter++
        flowDiamondRoot.value = counter
        return flowDiamondLeaf.value
    }

    @Benchmark fun signals_dynamicBranchSwitch(): Int {
        sigBranchToggle.value = !sigBranchToggle.value
        return sink
    }

    @Benchmark fun compose_dynamicBranchSwitch(): Int {
        cmpBranchToggle.value = !cmpBranchToggle.value
        Snapshot.sendApplyNotifications()
        return sink
    }

    @Benchmark fun stateFlow_dynamicBranchSwitch(): Int {
        flowBranchToggle.value = !flowBranchToggle.value
        return sink
    }
}
