package dev.marcellogalhardo.signals.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SignalTest {

    @Test
    fun `signal reads writes and ignores equal updates`() {
        val count = signal(0)
        var runs = 0
        val dispose = effect {
            val _ = count.value
            runs++
        }
        assertEquals(1, runs)

        // Writing equal value must be no-op.
        count.value = 0
        assertEquals(1, runs)

        count.value = 1
        assertEquals(1, count.value)
        assertEquals(2, runs)

        count.update { it + 10 }
        assertEquals(11, count.peek())
        assertEquals(3, runs)

        dispose.dispose()
    }

    @Test
    fun `signal supports property delegation`() {
        val backing = signal("hello")
        var text by backing
        val readonly: Signal<String> = backing
        val delegatedRead by readonly

        assertEquals("hello", text)
        assertEquals("hello", delegatedRead)

        text = "world"
        assertEquals("world", backing.value)
        assertEquals("world", delegatedRead)
    }

    @Test
    fun `nullable signal and computed memoize null values properly`() {
        val source = signal<String?>(null)
        var computeRuns = 0
        val derived = computed {
            computeRuns++
            source.value
        }

        // First read returns null and must bump version so next read stays memoized.
        assertEquals(null, derived.value)
        assertEquals(1, computeRuns)
        assertEquals(null, derived.value)
        assertEquals(1, computeRuns)

        source.value = "ok"
        assertEquals("ok", derived.value)
        assertEquals(2, computeRuns)

        source.value = null
        assertEquals(null, derived.value)
        assertEquals(3, computeRuns)
    }

    @Test
    fun `subscribe emits immediately and does not track inner reads`() {
        val primary = signal(1)
        val other = signal(100)
        val observed = mutableListOf<Pair<Int, Int>>()

        val unsubscribe = primary.subscribe { v ->
            // Reading other inside subscribe listener must not subscribe to other.
            observed.add(v to other.value)
        }

        assertEquals(listOf(1 to 100), observed)

        other.value = 200
        assertEquals(listOf(1 to 100), observed)

        primary.value = 2
        assertEquals(listOf(1 to 100, 2 to 200), observed)

        unsubscribe.dispose()
        primary.value = 3
        assertEquals(listOf(1 to 100, 2 to 200), observed)
    }
}
