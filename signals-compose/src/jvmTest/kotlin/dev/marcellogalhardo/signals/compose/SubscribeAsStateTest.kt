package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.getValue
import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.signal
import kotlin.test.Test
import kotlin.test.assertEquals

class SubscribeAsStateTest {

    @Test
    fun `subscribeAsState tracks signal updates and disposes on leave`() = runCompositionTest {
        val count = signal(0)
        val observed = mutableListOf<Int>()

        setContent {
            val current by count.subscribeAsState()
            observed.add(current)
        }
        assertEquals(listOf(0), observed)

        count.value = 1
        advanceFrame()
        assertEquals(listOf(0, 1), observed)

        // Writing equal value does not recompose.
        count.value = 1
        advanceFrame()
        assertEquals(listOf(0, 1), observed)

        // Leaving composition unsubscribes.
        dispose()
        count.value = 2
        advanceFrame()
        assertEquals(listOf(0, 1), observed)
    }

    @Test
    fun `subscribeAsState with selector skips recomposition when slice unchanged`() =
        runCompositionTest {
            data class User(val name: String, val age: Int)

            val user = signal(User("Ada", 30))
            val observedNames = mutableListOf<String>()

            setContent {
                val name by user.subscribeAsState { it.name }
                observedNames.add(name)
            }
            assertEquals(listOf("Ada"), observedNames)

            // Changing age leaves selected name unchanged -> no recomposition.
            user.value = User("Ada", 31)
            advanceFrame()
            assertEquals(listOf("Ada"), observedNames)

            // Changing name triggers recomposition.
            user.value = User("Grace", 31)
            advanceFrame()
            assertEquals(listOf("Ada", "Grace"), observedNames)
        }

    @Test
    fun `subscribeAsState batches multiple writes into single recomposition`() = runCompositionTest {
        val first = signal("Ada")
        val last = signal("Lovelace")
        val fullName = computed { "${first.value} ${last.value}" }
        val observed = mutableListOf<String>()

        setContent {
            val text by fullName.subscribeAsState()
            observed.add(text)
        }
        assertEquals(listOf("Ada Lovelace"), observed)

        batch {
            first.value = "Grace"
            last.value = "Hopper"
        }
        advanceFrame()
        assertEquals(listOf("Ada Lovelace", "Grace Hopper"), observed)
    }
}
