package dev.marcellogalhardo.signals.benchmarks

import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State

/** Deep graph propagation benchmarks across chain depth and stacked diamond layers. */
@State(Scope.Benchmark)
open class SignalsDepthBenchmark {

    @Param("1", "10", "100", "500")
    var depth: Int = 1

    private lateinit var chainRoot: MutableSignal<Int>
    private lateinit var chainLeaf: Signal<Int>
    private lateinit var diamondRoot: MutableSignal<Int>
    private lateinit var diamondLeaf: Signal<Int>
    private var counter: Int = 0

    @Setup
    fun setup() {
        chainRoot = signal(0)
        var current: Signal<Int> = chainRoot
        repeat(depth) {
            val prev = current
            current = computed { prev.value + 1 }
        }
        chainLeaf = current

        diamondRoot = signal(1)
        var stacked: Signal<Int> = diamondRoot
        repeat(depth) {
            val prev = stacked
            val left = computed { prev.value + 1 }
            val right = computed { prev.value + 2 }
            stacked = computed { left.value + right.value }
        }
        diamondLeaf = stacked
    }

    @Benchmark
    fun computedDeepChain(): Int {
        counter++
        chainRoot.value = counter
        return chainLeaf.value
    }

    @Benchmark
    fun computedStackedDiamonds(): Int {
        counter++
        diamondRoot.value = counter
        return diamondLeaf.value
    }
}
