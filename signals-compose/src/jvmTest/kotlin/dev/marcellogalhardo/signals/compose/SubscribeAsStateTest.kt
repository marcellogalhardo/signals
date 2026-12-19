package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.getValue
import dev.marcellogalhardo.signals.core.setValue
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

    @Test
    fun `subscribeAsState calculation tracks delegated signals and dynamic branches`() =
        runCompositionTest {
            class Store {
                var showSecondary by signal(false)
                var primary by signal("A")
                var secondary by signal("B")
            }

            val store = Store()
            val observed = mutableListOf<String>()

            setContent {
                val active by subscribeAsState {
                    if (store.showSecondary) store.secondary else store.primary
                }
                observed.add(active)
            }
            assertEquals(listOf("A"), observed)

            // Inactive branch update does not recompose.
            store.secondary = "B2"
            advanceFrame()
            assertEquals(listOf("A"), observed)

            // Switching branch subscribes to secondary and recomposes.
            store.showSecondary = true
            advanceFrame()
            assertEquals(listOf("A", "B2"), observed)

            // Updating now-inactive primary does not recompose.
            store.primary = "A2"
            advanceFrame()
            assertEquals(listOf("A", "B2"), observed)
        }

    @Test
    fun `subscribeAsState calculation resets when keys change`() = runCompositionTest {
        val count = signal(1)
        var prefix by mutableStateOf("v1")
        val observed = mutableListOf<String>()

        setContent {
            val label by subscribeAsState(prefix) { "$prefix:${count.value}" }
            observed.add(label)
        }
        assertEquals(listOf("v1:1"), observed)

        prefix = "v2"
        advanceFrame()
        assertEquals(listOf("v1:1", "v2:1"), observed)

        count.value = 2
        advanceFrame()
        assertEquals(listOf("v1:1", "v2:1", "v2:2"), observed)
    }
}
