package dev.marcellogalhardo.signals.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SignalLifecycleTest {

    @Test
    fun `signal fires onActive on 0 to 1 and onInactive on 1 to 0 only`() {
        val events = mutableListOf<String>()
        val count = signal(
            initialValue = 0,
            onActive = { events.add("active:${peek()}") },
            onInactive = { events.add("inactive:${peek()}") },
        )

        // Plain reads without subscriber do not activate.
        assertEquals(0, count.value)
        assertEquals(emptyList(), events)

        val d1 = count.subscribe {}
        assertEquals(listOf("active:0"), events)

        // 1 -> 2 must not re-fire onActive.
        val d2 = count.subscribe {}
        assertEquals(listOf("active:0"), events)

        // 2 -> 1 must not fire onInactive.
        d1.close()
        assertEquals(listOf("active:0"), events)

        // 1 -> 0 fires onInactive.
        d2.close()
        assertEquals(listOf("active:0", "inactive:0"), events)

        // 0 -> 1 again fires onActive again.
        val d3 = count.subscribe {}
        assertEquals(listOf("active:0", "inactive:0", "active:0"), events)
        d3.close()
        assertEquals(listOf("active:0", "inactive:0", "active:0", "inactive:0"), events)
    }

    @Test
    fun `onActive writing to signal updates subscribers without deadlock`() {
        val seen = mutableListOf<Int>()
        val s = signal(
            initialValue = 0,
            onActive = { value = 42 },
        )

        val dispose = s.subscribe { seen.add(it) }
        assertEquals(listOf(0, 42), seen)
        dispose.close()
    }

    @Test
    fun `reads inside onActive do not leak into calling effect dependencies`() {
        val other = signal(10)
        var readInOnActive = 0
        val source = signal(
            initialValue = 1,
            onActive = { readInOnActive = other.value },
        )

        var effectRuns = 0
        val dispose = effect {
            effectRuns++
            val _ = source.value
        }

        assertEquals(1, effectRuns)
        assertEquals(10, readInOnActive)

        // Changing 'other' must NOT re-run effect because it was only read in onActive.
        other.value = 20
        assertEquals(1, effectRuns)

        dispose.close()
    }

    @Test
    fun `cascades onActive and onInactive through lazy computed chain`() {
        val events = mutableListOf<String>()
        val base = signal(
            initialValue = 2,
            onActive = { events.add("base:active") },
            onInactive = { events.add("base:inactive") },
        )
        val doubled = computed(
            onActive = { events.add("doubled:active") },
            onInactive = { events.add("doubled:inactive") },
        ) {
            base.value * 2
        }
        val quad = computed(
            onActive = { events.add("quad:active") },
            onInactive = { events.add("quad:inactive") },
        ) {
            doubled.value * 2
        }

        // Untracked read computes lazily without activating lifecycle callbacks.
        assertEquals(8, quad.value)
        assertEquals(emptyList(), events)

        val dispose = quad.subscribe {}
        assertEquals(listOf("base:active", "doubled:active", "quad:active"), events)

        events.clear()
        dispose.close()
        assertEquals(listOf("quad:inactive", "doubled:inactive", "base:inactive"), events)
    }

    @Test
    fun `cold computed chain activates upstream before downstream on first subscribe`() {
        val events = mutableListOf<String>()
        val base = signal(
            initialValue = 2,
            onActive = { events.add("base:active") },
            onInactive = { events.add("base:inactive") },
        )
        val doubled = computed(
            onActive = { events.add("doubled:active") },
            onInactive = { events.add("doubled:inactive") },
        ) {
            base.value * 2
        }
        val quad = computed(
            onActive = { events.add("quad:active") },
            onInactive = { events.add("quad:inactive") },
        ) {
            doubled.value * 2
        }

        // Subscribe directly without any prior read (cold computed chain).
        val dispose = quad.subscribe {}
        assertEquals(listOf("base:active", "doubled:active", "quad:active"), events)

        events.clear()
        dispose.close()
        assertEquals(listOf("quad:inactive", "doubled:inactive", "base:inactive"), events)
    }

    @Test
    fun `effect re-run does not churn onInactive and onActive for retained dependency`() {
        val events = mutableListOf<String>()
        val stable = signal(
            initialValue = 1,
            onActive = { events.add("active") },
            onInactive = { events.add("inactive") },
        )
        val trigger = signal(0)
        var lastSum = 0

        val dispose = effect {
            lastSum = trigger.value + stable.value
        }

        assertEquals(1, lastSum)
        assertEquals(listOf("active"), events)

        // Re-running effect keeps 'stable' subscribed -> zero churn.
        trigger.value = 5
        trigger.value = 10
        assertEquals(11, lastSum)
        assertEquals(listOf("active"), events)

        dispose.close()
        assertEquals(listOf("active", "inactive"), events)
    }

    @Test
    fun `swapping subscribers inside batch avoids onInactive and onActive flicker`() {
        val events = mutableListOf<String>()
        val source = signal(
            initialValue = 1,
            onActive = { events.add("active") },
            onInactive = { events.add("inactive") },
        )

        val d1 = source.subscribe {}
        assertEquals(listOf("active"), events)

        var d2: AutoCloseable? = null
        batch {
            // Count dips to 0 and immediately back to 1 inside one batch.
            d1.close()
            d2 = source.subscribe {}
        }

        // Deferred flush sees node still active -> no flicker.
        assertEquals(listOf("active"), events)

        d2!!.close()
        assertEquals(listOf("active", "inactive"), events)
    }

    @Test
    fun `dynamic branch switch deactivates dropped source and activates new source`() {
        val events = mutableListOf<String>()
        val useA = signal(true)
        val a = signal(
            initialValue = "A",
            onActive = { events.add("A:active") },
            onInactive = { events.add("A:inactive") },
        )
        val b = signal(
            initialValue = "B",
            onActive = { events.add("B:active") },
            onInactive = { events.add("B:inactive") },
        )

        var seen = ""
        val dispose = effect {
            seen = if (useA.value) a.value else b.value
        }

        assertEquals("A", seen)
        assertEquals(listOf("A:active"), events)

        events.clear()
        useA.value = false
        assertEquals("B", seen)
        assertEquals(listOf("B:active", "A:inactive"), events)

        events.clear()
        dispose.close()
        assertEquals(listOf("B:inactive"), events)
    }

    @Test
    fun `throwing onActive does not wedge subsequent lifecycle callbacks`() {
        val events = mutableListOf<String>()
        var shouldThrow = true
        val s = signal(
            initialValue = 0,
            onActive = {
                events.add("active")
                if (shouldThrow) throw IllegalStateException("boom")
            },
            onInactive = { events.add("inactive") },
        )

        assertFailsWith<IllegalStateException> {
            val _ = s.subscribe {}
        }

        // Subsequent signal with lifecycle callbacks still drains normally.
        shouldThrow = false
        val events2 = mutableListOf<String>()
        val s2 = signal(
            initialValue = 1,
            onActive = { events2.add("s2:active") },
            onInactive = { events2.add("s2:inactive") },
        )
        val d2 = s2.subscribe {}
        d2.close()
        assertEquals(listOf("s2:active", "s2:inactive"), events2)
    }
}
