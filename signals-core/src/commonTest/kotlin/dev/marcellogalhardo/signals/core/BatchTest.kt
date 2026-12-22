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

        dispose.close()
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

        disposeBad.close()
        disposeSibling.close()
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

        dispose.close()
    }

    @Test
    fun `untracked skips tracking across nested calls and restores outer tracking`() {
        val before = signal(1)
        val nestedA = signal(10)
        val nestedB = signal(100)
        val after = signal(1000)

        fun readDeep(): Int = nestedB.value
        fun readMid(): Int = nestedA.value + untracked { readDeep() }

        var runs = 0
        var sum = 0
        val dispose = effect {
            runs++
            sum = before.value + untracked { readMid() } + after.value
        }

        assertEquals(1, runs)
        assertEquals(1111, sum)

        // Neither nested signal should trigger outer effect.
        nestedA.value = 20
        nestedB.value = 200
        assertEquals(1, runs)

        // Signals read before and after untracked stay tracked.
        before.value = 2
        assertEquals(2, runs)
        assertEquals(1222, sum)

        after.value = 2000
        assertEquals(3, runs)
        assertEquals(2222, sum)

        dispose.close()
    }

    @Test
    fun `untracked reading dirty computed refreshes it without subscribing outer effect`() {
        val base = signal(2)
        val doubled = computed { base.value * 2 }
        val trigger = signal(0)

        var effectRuns = 0
        var seen = 0
        val dispose = effect {
            effectRuns++
            val t = trigger.value
            seen = t + untracked { doubled.value }
        }

        assertEquals(1, effectRuns)
        assertEquals(4, seen)

        // Updating base dirties doubled, but outer effect must not re-run.
        base.value = 5
        assertEquals(1, effectRuns)

        // Triggering outer effect reads fresh recomputed value (10), not stale (4).
        trigger.value = 1
        assertEquals(2, effectRuns)
        assertEquals(11, seen)

        dispose.close()
    }

    @Test
    fun `action batches writes and returns result`() {
        val first = signal("Marcello")
        val last = signal("Galhardo")
        val fullName = computed { "${first.value} ${last.value}" }
        val seen = mutableListOf<String>()

        val dispose = effect { seen.add(fullName.value) }
        assertEquals(listOf("Marcello Galhardo"), seen)

        val result = action {
            first.value = "Ada"
            action {
                last.value = "Lovelace"
            }
            // Inner action ended, outer still active -> effect waits.
            assertEquals(1, seen.size)
            "done"
        }

        assertEquals("done", result)
        assertEquals(listOf("Marcello Galhardo", "Ada Lovelace"), seen)

        dispose.close()
    }

    @Test
    fun `action does not track reads inside active effect`() {
        val trigger = signal(0)
        val hidden = signal(10)
        val target = signal(0)
        var runs = 0

        val dispose = effect {
            runs++
            val t = trigger.value
            action {
                // Reading hidden inside action must not subscribe this effect.
                target.value = t + hidden.value
            }
        }

        assertEquals(1, runs)
        assertEquals(10, target.value)

        hidden.value = 20
        assertEquals(1, runs)
        assertEquals(10, target.value)

        trigger.value = 5
        assertEquals(2, runs)
        assertEquals(25, target.value)

        dispose.close()
    }

    @Test
    fun `action unwinds batch and restores tracking when block throws`() {
        val tracked = signal(1)
        val other = signal(0)
        var runs = 0
        var lastTracked = 0

        val dispose = effect {
            runs++
            assertFailsWith<IllegalStateException> {
                action {
                    other.value = 1
                    throw IllegalStateException("boom")
                }
            }
            // Tracking must be restored after throwing action.
            lastTracked = tracked.value
        }

        assertEquals(1, runs)
        assertEquals(1, lastTracked)
        assertEquals(1, other.value)

        tracked.value = 2
        assertEquals(2, runs)
        assertEquals(2, lastTracked)

        dispose.close()
    }
}
