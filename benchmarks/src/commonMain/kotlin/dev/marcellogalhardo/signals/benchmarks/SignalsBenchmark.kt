package dev.marcellogalhardo.signals.benchmarks

import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
import dev.marcellogalhardo.signals.core.signal
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown

/** Microbenchmarks and graph-scale stress benchmarks for core reactive primitives. */
@State(Scope.Benchmark)
open class SignalsBenchmark {

    private lateinit var source: MutableSignal<Int>
    private lateinit var diamondRoot: MutableSignal<Int>
    private lateinit var diamondLeaf: Signal<Int>
    private lateinit var stackedDiamondRoot: MutableSignal<Int>
    private lateinit var stackedDiamondLeaf: Signal<Int>
    private lateinit var chain10Root: MutableSignal<Int>
    private lateinit var chain10Leaf: Signal<Int>
    private lateinit var chain100Root: MutableSignal<Int>
    private lateinit var chain100Leaf: Signal<Int>
    private lateinit var effectSource: MutableSignal<Int>
    private lateinit var fanOutSource: MutableSignal<Int>
    private lateinit var fanInSources: Array<MutableSignal<Int>>
    private lateinit var fanInSum: Signal<Int>
    private lateinit var branchToggle: MutableSignal<Boolean>
    private lateinit var branchA: MutableSignal<Int>
    private lateinit var branchB: MutableSignal<Int>
    private lateinit var branchSelected: Signal<Int>
    private lateinit var batchWideSource: MutableSignal<Int>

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

        // 20 stacked diamonds (60 computed nodes): tests glitch-free O(N) vs exponential push.
        stackedDiamondRoot = signal(1)
        var stacked: Signal<Int> = stackedDiamondRoot
        repeat(20) {
            val prev = stacked
            val l = computed { prev.value + 1 }
            val r = computed { prev.value + 2 }
            stacked = computed { l.value + r.value }
        }
        stackedDiamondLeaf = stacked

        chain10Root = signal(0)
        var current10: Signal<Int> = chain10Root
        repeat(10) {
            val prev = current10
            current10 = computed { prev.value + 1 }
        }
        chain10Leaf = current10

        chain100Root = signal(0)
        var current100: Signal<Int> = chain100Root
        repeat(100) {
            val prev = current100
            current100 = computed { prev.value + 1 }
        }
        chain100Leaf = current100

        effectSource = signal(0)
        handles.add(effect { effectSink = effectSource.value })

        fanOutSource = signal(0)
        repeat(100) {
            handles.add(effect { effectSink += fanOutSource.value })
        }

        fanInSources = Array(100) { signal(it) }
        fanInSum = computed {
            var sum = 0
            for (s in fanInSources) sum += s.value
            sum
        }
        // Prime initial links for steady-state measurement.
        effectSink = fanInSum.value

        branchToggle = signal(false)
        branchA = signal(1)
        branchB = signal(2)
        branchSelected = computed {
            if (branchToggle.value) branchA.value else branchB.value
        }
        handles.add(effect { effectSink = branchSelected.value })

        batchWideSource = signal(0)
        repeat(10) {
            handles.add(effect { effectSink += batchWideSource.value })
        }
    }

    @TearDown
    fun tearDown() {
        for (handle in handles) handle.close()
        handles.clear()
    }

    @Benchmark
    fun signalRead(): Int = source.value

    @Benchmark
    fun signalWrite(): Int {
        counter++
        source.value = counter
        return counter
    }

    @Benchmark
    fun signalWriteSameValue(): Int {
        source.value = 0
        return 0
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
    fun batch10Writes(): Int {
        batch {
            repeat(10) {
                counter++
                effectSource.value = counter
            }
        }
        return effectSink
    }

    @Benchmark
    fun batch100WritesTo10Effects(): Int {
        batch {
            repeat(100) {
                counter++
                batchWideSource.value = counter
            }
        }
        return effectSink
    }

    @Benchmark
    fun computedDiamond(): Int {
        counter++
        diamondRoot.value = counter
        return diamondLeaf.value
    }

    @Benchmark
    fun computedStackedDiamonds20(): Int {
        counter++
        stackedDiamondRoot.value = counter
        return stackedDiamondLeaf.value
    }

    @Benchmark
    fun computedDeepChain10(): Int {
        counter++
        chain10Root.value = counter
        return chain10Leaf.value
    }

    @Benchmark
    fun computedDeepChain100(): Int {
        counter++
        chain100Root.value = counter
        return chain100Leaf.value
    }

    @Benchmark
    fun dynamicBranchSwitch(): Int {
        branchToggle.value = !branchToggle.value
        return effectSink
    }

    @Benchmark
    fun fanOut100Effects(): Int {
        counter++
        fanOutSource.value = counter
        return effectSink
    }

    @Benchmark
    fun fanIn100Signals(): Int {
        counter++
        fanInSources[counter % 100].value = counter
        return fanInSum.value
    }
}
