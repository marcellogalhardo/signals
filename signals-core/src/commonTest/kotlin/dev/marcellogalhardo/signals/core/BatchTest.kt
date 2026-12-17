package dev.marcellogalhardo.signals.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BatchTest {

    @Test
    fun `batch defers effects until outermost batch exits`() {
        val first = signal("Marcello")
        val last = signal("Galhardo")
        val fullName = computed { "${first.value} ${last.value}" }
        val seen = mutableListOf<String>()

        val dispose = effect { seen.add(fullName.value) }
        assertEquals(listOf("Marcello Galhardo"), seen)

        var insideBatchRead = ""
        val returned = batch {
            first.value = "Ada"
            batch {
                last.value = "Lovelace"
                // Reading computed inside batch still returns fresh value.
                insideBatchRead = fullName.value
            }
            // Inner batch ended, outer still active -> effect has not flushed yet.
            assertEquals(1, seen.size)
            42
        }

        assertEquals(42, returned)
        assertEquals("Ada Lovelace", insideBatchRead)
        assertEquals(listOf("Marcello Galhardo", "Ada Lovelace"), seen)

        dispose.dispose()
    }

    @Test
    fun `throwing effect in batch still flushes sibling effects and unwinds batch`() {
        val s = signal(0)
        val seenBySibling = mutableListOf<Int>()

        val disposeBad = effect {
            if (s.value == 1) throw IllegalStateException("bad effect")
        }
        val disposeSibling = effect {
            seenBySibling.add(s.value)
        }

        assertEquals(listOf(0), seenBySibling)

        assertFailsWith<IllegalStateException> {
            batch {
                s.value = 1
            }
        }
        // Sibling effect still flushed despite bad effect throwing.
        assertEquals(listOf(0, 1), seenBySibling)

        // Batch depth unwound cleanly -> subsequent writes flush normally.
        s.value = 2
        assertEquals(listOf(0, 1, 2), seenBySibling)

        disposeBad.dispose()
        disposeSibling.dispose()
    }

    @Test
    fun `untracked reads without subscribing`() {
        val tracked = signal(1)
        val ignored = signal(10)
        var effectRuns = 0
        var lastSum = 0

        val dispose = effect {
            effectRuns++
            lastSum = tracked.value + untracked { ignored.value }
        }

        assertEquals(1, effectRuns)
        assertEquals(11, lastSum)

        ignored.value = 20
        assertEquals(1, effectRuns)

        tracked.value = 2
        assertEquals(2, effectRuns)
        assertEquals(22, lastSum)

        dispose.dispose()
    }
}
