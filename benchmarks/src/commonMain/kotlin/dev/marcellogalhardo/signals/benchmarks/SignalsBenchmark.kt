package dev.marcellogalhardo.signals.benchmarks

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

/** O(1) core primitive microbenchmarks: reads, writes, effects, branch switching, and single diamond. */
@State(Scope.Benchmark)
open class SignalsBenchmark {

    private lateinit var source: MutableSignal<Int>
    private lateinit var diamondRoot: MutableSignal<Int>
    private lateinit var diamondLeaf: Signal<Int>
    private lateinit var effectSource: MutableSignal<Int>
    private lateinit var branchToggle: MutableSignal<Boolean>
    private lateinit var branchA: MutableSignal<Int>
    private lateinit var branchB: MutableSignal<Int>
    private lateinit var branchSelected: Signal<Int>

    private val handles = ArrayList<AutoCloseable>()
    private var effectSink: Int = 0
    private var counter: Int = 0

    @Setup
    fun setup() {
        source = signal(0)

        diamondRoot = signal(1)
        val left = computed { diamondRoot.value * 2 }
        val right = computed { diamondRoot.value * 3 }
        diamondLeaf = computed { left.value + right.value }

        effectSource = signal(0)
        handles.add(effect { effectSink = effectSource.value })

        branchToggle = signal(false)
        branchA = signal(1)
        branchB = signal(2)
        branchSelected = computed {
            if (branchToggle.value) branchA.value else branchB.value
        }
        handles.add(effect { effectSink = branchSelected.value })
    }

    @TearDown
    fun tearDown() {
        for (handle in handles) handle.close()
        handles.clear()
    }

    @Benchmark
    fun signalRead(): Int = source.value

    @Benchmark
    fun signalWriteSameValue(): Int {
        source.value = 0
        return 0
    }

    @Benchmark
    fun signalWrite(): Int {
        counter++
        source.value = counter
        return counter
    }

    @Benchmark
    fun effectNotification(): Int {
        counter++
        effectSource.value = counter
        return effectSink
    }

    @Benchmark
    fun effectCreateAndClose(): Int {
        val handle = effect { effectSink = source.value }
        handle.close()
        return effectSink
    }

    @Benchmark
    fun dynamicBranchSwitch(): Int {
        branchToggle.value = !branchToggle.value
        return effectSink
    }

    @Benchmark
    fun computedDiamond(): Int {
        counter++
        diamondRoot.value = counter
        return diamondLeaf.value
    }
}
