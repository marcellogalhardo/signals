package dev.marcellogalhardo.signals.compose

import dev.marcellogalhardo.signals.core.signal
import kotlin.test.Test
import kotlin.test.assertEquals

class SignalEffectTest {

    @Test
    fun `SignalEffect runs reactively and invokes onDispose on rerun and leave`() =
        runCompositionTest {
            val count = signal(1)
            val log = mutableListOf<String>()

            setContent {
                SignalEffect {
                    val current = count.value
                    log.add("run:$current")
                    onDispose { log.add("cleanup:$current") }
                }
            }
            assertEquals(listOf("run:1"), log)

            count.value = 2
            assertEquals(listOf("run:1", "cleanup:1", "run:2"), log)

            dispose()
            assertEquals(listOf("run:1", "cleanup:1", "run:2", "cleanup:2"), log)

            // Disposed effect ignores further writes.
            count.value = 3
            assertEquals(listOf("run:1", "cleanup:1", "run:2", "cleanup:2"), log)
        }
}
