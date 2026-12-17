package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.getValue
import dev.marcellogalhardo.signals.core.MutableSignal
import dev.marcellogalhardo.signals.core.Signal
import dev.marcellogalhardo.signals.core.signal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class RememberSignalTest {

    @Test
    fun `rememberSignal evaluates calculation once and survives recomposition`() = runCompositionTest {
        val trigger = signal(0)
        val instances = mutableListOf<MutableSignal<String>>()
        var initCount = 0

        setContent {
            val _ = trigger.subscribeAsState().value
            val local = rememberSignal {
                initCount++
                "init"
            }
            instances.add(local)
        }
        assertEquals(1, instances.size)
        assertEquals(1, initCount)

        trigger.value = 1
        advanceFrame()
        assertEquals(2, instances.size)
        assertEquals(1, initCount)
        assertSame(instances[0], instances[1])
    }

    @Test
    fun `rememberSignal recreates when keys change`() = runCompositionTest {
        val key = signal("a")
        val instances = mutableListOf<MutableSignal<String>>()

        setContent {
            val currentKey by key.subscribeAsState()
            val local = rememberSignal(currentKey) { "val:$currentKey" }
            instances.add(local)
        }
        assertEquals("val:a", instances.last().value)

        key.value = "b"
        advanceFrame()
        assertEquals("val:b", instances.last().value)
        assertNotSame(instances[0], instances[1])
    }

    @Test
    fun `rememberComputed derives value and recreates when keys change`() = runCompositionTest {
        val factor = signal(2)
        val input = signal(5)
        val computedInstances = mutableListOf<Signal<Int>>()
        val results = mutableListOf<Int>()

        setContent {
            val f by factor.subscribeAsState()
            val derived = rememberComputed(f) { input.value * f }
            computedInstances.add(derived)
            val result by derived.subscribeAsState()
            results.add(result)
        }
        assertEquals(listOf(10), results)

        // Input changes while key stays same -> same computed instance, updated result.
        input.value = 6
        advanceFrame()
        assertEquals(listOf(10, 12), results)
        assertSame(computedInstances[0], computedInstances[1])

        // Key changes -> new computed instance created.
        factor.value = 3
        advanceFrame()
        assertEquals(18, results.last())
        assertNotSame(computedInstances[1], computedInstances.last())
    }
}
