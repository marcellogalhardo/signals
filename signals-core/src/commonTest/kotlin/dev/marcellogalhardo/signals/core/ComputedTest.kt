package dev.marcellogalhardo.signals.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComputedTest {

    @Test
    fun `computed is lazy and memoized`() {
        val a = signal(2)
        var computeRuns = 0
        val doubled = computed {
            computeRuns++
            a.value * 2
        }

        // Lazy: does not run until first read.
        assertEquals(0, computeRuns)

        assertEquals(4, doubled.value)
        assertEquals(1, computeRuns)

        // Cached: repeated reads do not recompute.
        assertEquals(4, doubled.value)
        assertEquals(4, doubled.peek())
        assertEquals(1, computeRuns)

        a.value = 5
        // Still lazy without active effect: waits for next read.
        assertEquals(1, computeRuns)

        assertEquals(10, doubled.value)
        assertEquals(2, computeRuns)
    }

    @Test
    fun `computed skips downstream when derived value stays equal`() {
        val n = signal(2)
        val isEven = computed { n.value % 2 == 0 }
        var effectRuns = 0

        val dispose = effect {
            val _ = isEven.value
            effectRuns++
        }
        assertEquals(1, effectRuns)

        // 2 -> 4: n changes, isEven stays true -> effect must not re-run.
        n.value = 4
        assertEquals(1, effectRuns)

        // 4 -> 5: isEven flips to false -> effect runs.
        n.value = 5
        assertEquals(2, effectRuns)

        dispose.close()
    }

    @Test
    fun `diamond graph is glitch free`() {
        //   root
        //   /  \
        // left right
        //   \  /
        //  bottom
        val root = signal(1)
        val left = computed { root.value * 2 }
        val right = computed { root.value * 10 }
        var bottomRuns = 0
        val bottom = computed {
            bottomRuns++
            left.value + right.value
        }

        val observed = mutableListOf<Int>()
        val dispose = effect { observed.add(bottom.value) }

        assertEquals(listOf(12), observed)
        assertEquals(1, bottomRuns)

        // Single root change must compute bottom once and emit no intermediate state.
        root.value = 2
        assertEquals(listOf(12, 24), observed)
        assertEquals(2, bottomRuns)

        dispose.close()
    }

    @Test
    fun `deep multi-layer diamond computes each node once per update`() {
        val root = signal(1)
        var totalComputes = 0
        var prev: Signal<Int> = root
        val layers = 20

        // 20 stacked diamonds: naive push would explode to 2^20 evals; pull must do 3 * 20 = 60.
        repeat(layers) {
            val input = prev
            val left = computed {
                totalComputes++
                input.value + 1
            }
            val right = computed {
                totalComputes++
                input.value + 2
            }
            prev = computed {
                totalComputes++
                (left.value + right.value) / 2
            }
        }

        val tip = prev
        val observed = mutableListOf<Int>()
        val dispose = effect { observed.add(tip.value) }

        assertEquals(layers * 3, totalComputes)
        val firstValue = observed.single()

        root.value = 2
        assertEquals(layers * 6, totalComputes)
        assertEquals(listOf(firstValue, firstValue + 1), observed)

        dispose.close()
    }

    @Test
    fun `computed prunes stale dependencies on branch switch`() {
        val useA = signal(true)
        val a = signal("A1")
        val b = signal("B1")
        var computeRuns = 0

        val selected = computed {
            computeRuns++
            if (useA.value) a.value else b.value
        }

        val observed = mutableListOf<String>()
        val dispose = effect { observed.add(selected.value) }

        assertEquals(listOf("A1"), observed)
        assertEquals(1, computeRuns)

        // Inactive branch b must not trigger recompute.
        b.value = "B2"
        assertEquals(1, computeRuns)

        // Flip branch to b; a becomes inactive and gets pruned.
        useA.value = false
        assertEquals(listOf("A1", "B2"), observed)
        assertEquals(2, computeRuns)

        a.value = "A2"
        assertEquals(2, computeRuns)

        b.value = "B3"
        assertEquals(listOf("A1", "B2", "B3"), observed)
        assertEquals(3, computeRuns)

        dispose.close()
    }

    @Test
    fun `reordering tracked dependencies keeps all edges intact`() {
        val flip = signal(false)
        val a = signal(1)
        val b = signal(10)
        val sum = computed {
            if (flip.value) {
                b.value + a.value
            } else {
                a.value + b.value
            }
        }

        val observed = mutableListOf<Int>()
        val dispose = effect { observed.add(sum.value) }
        assertEquals(listOf(11), observed)

        // Flip read order from (a, b) to (b, a) to exercise LinkNode tail-move rewiring.
        flip.value = true
        a.value = 2
        b.value = 20
        assertEquals(listOf(11, 12, 22), observed)

        // Flip back to (a, b) and verify both sources still notify.
        flip.value = false
        b.value = 30
        a.value = 3
        assertEquals(listOf(11, 12, 22, 32, 33), observed)

        dispose.close()
    }

    @Test
    fun `computed caches thrown error and recovers on next valid input`() {
        val divisor = signal(0)
        var computeRuns = 0
        val ratio = computed {
            computeRuns++
            val d = divisor.value
            // Explicit check: Kotlin/JS int division by zero returns 0 instead of throwing.
            require(d != 0) { "divisor must not be zero" }
            10 / d
        }

        assertFailsWith<IllegalArgumentException> { ratio.value }
        assertEquals(1, computeRuns)

        // Second read rethrows cached error without recomputing.
        assertFailsWith<IllegalArgumentException> { ratio.value }
        assertEquals(1, computeRuns)

        // Valid upstream value clears error state.
        divisor.value = 2
        assertEquals(5, ratio.value)
        assertEquals(2, computeRuns)
    }

    @Test
    fun `computed detects dependency cycle`() {
        var b: Signal<Int>? = null
        val a = computed { b!!.value + 1 }
        b = computed { a.value + 1 }

        assertFailsWith<IllegalStateException> { a.value }
    }

    @Test
    fun `computed detaches from upstream after last effect disposes`() {
        val source = signal(1)
        val sourceNode = source as SignalNode
        val derived = computed { source.value * 2 }

        assertTrue(sourceNode.targets == null)

        val dispose = effect {
            val _ = derived.value
        }
        assertFalse(sourceNode.targets == null)

        dispose.close()
        // No downstream targets left -> computed detached so GC can reclaim it.
        assertTrue(sourceNode.targets == null)
    }
}
