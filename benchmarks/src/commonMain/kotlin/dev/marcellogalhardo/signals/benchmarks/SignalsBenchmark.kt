package dev.marcellogalhardo.signals.benchmarks

import dev.marcellogalhardo.signals.core.Disposable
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

/** Microbenchmarks for core reactive primitives: reads, writes, diamond graphs, deep chains, effects, and batching. */
@State(Scope.Benchmark)
open class SignalsBenchmark {

    private lateinit var source: MutableSignal<Int>
    private lateinit var diamondRoot: MutableSignal<Int>
    private lateinit var diamondLeaf: Signal<Int>
    private lateinit var chainRoot: MutableSignal<Int>
    private lateinit var chainLeaf: Signal<Int>
    private lateinit var effectSource: MutableSignal<Int>
    private lateinit var effectHandle: Disposable
    private var effectSink: Int = 0
    private var counter: Int = 0

    @Setup
    fun setup() {
        source = signal(0)

        diamondRoot = signal(1)
        val left = computed { diamondRoot.value * 2 }
        val right = computed { diamondRoot.value * 3 }
        diamondLeaf = computed { left.value + right.value }

        chainRoot = signal(0)
        var current: Signal<Int> = chainRoot
        repeat(10) {
            val prev = current
            current = computed { prev.value + 1 }
        }
        chainLeaf = current

        effectSource = signal(0)
        effectHandle = effect {
            effectSink = effectSource.value
        }
    }

    @TearDown
    fun tearDown() {
        effectHandle.dispose()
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
    fun computedDiamond(): Int {
        counter++
        diamondRoot.value = counter
        return diamondLeaf.value
    }

    @Benchmark
    fun computedDeepChain10(): Int {
        counter++
        chainRoot.value = counter
        return chainLeaf.value
    }

    @Benchmark
    fun effectNotification(): Int {
        counter++
        effectSource.value = counter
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
}
