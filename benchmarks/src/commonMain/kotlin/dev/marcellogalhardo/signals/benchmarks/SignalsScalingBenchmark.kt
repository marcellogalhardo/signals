package dev.marcellogalhardo.signals.benchmarks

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

/** Wide graph scaling benchmarks across powers of 10 from 1 to 100,000. */
@State(Scope.Benchmark)
open class SignalsScalingBenchmark {

    @Param("1", "10", "100", "1000", "10000", "100000")
    var size: Int = 1

    private lateinit var fanOutSource: MutableSignal<Int>
    private lateinit var fanInSources: Array<MutableSignal<Int>>
    private lateinit var fanInSum: Signal<Int>
    private lateinit var batchSource: MutableSignal<Int>

    private val handles = ArrayList<AutoCloseable>()
    private var sink: Int = 0
    private var counter: Int = 0

    @Setup
    fun setup() {
        fanOutSource = signal(0)
        repeat(size) {
            handles.add(effect { sink += fanOutSource.value })
        }

        fanInSources = Array(size) { signal(it) }
        fanInSum = computed {
            var sum = 0
            for (s in fanInSources) sum += s.value
            sum
        }
        // Prime initial dependency links for steady-state measurement.
        sink = fanInSum.value

        batchSource = signal(0)
        handles.add(effect { sink = batchSource.value })
    }

    @TearDown
    fun tearDown() {
        for (handle in handles) handle.close()
        handles.clear()
    }

    @Benchmark
    fun fanOutEffects(): Int {
        counter++
        fanOutSource.value = counter
        return sink
    }

    @Benchmark
    fun fanInSignals(): Int {
        counter++
        fanInSources[counter % size].value = counter
        return fanInSum.value
    }

    @Benchmark
    fun batchWrites(): Int {
        batch {
            repeat(size) {
                counter++
                batchSource.value = counter
            }
        }
        return sink
    }
}
