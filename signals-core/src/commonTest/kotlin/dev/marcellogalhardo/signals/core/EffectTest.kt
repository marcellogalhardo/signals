package dev.marcellogalhardo.signals.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EffectTest {

    @Test
    fun `effect runs cleanups in LIFO order before rerun and on dispose`() {
        val s = signal(1)
        val log = mutableListOf<String>()

        val dispose = effect {
            val current = s.value
            log.add("run:$current")
            onDispose { log.add("cleanup-outer:$current") }
            onDispose { log.add("cleanup-inner:$current") }
        }

        assertEquals(listOf("run:1"), log)

        s.value = 2
        assertEquals(
            listOf("run:1", "cleanup-inner:1", "cleanup-outer:1", "run:2"),
            log,
        )

        dispose.dispose()
        assertEquals(
            listOf(
                "run:1",
                "cleanup-inner:1",
                "cleanup-outer:1",
                "run:2",
                "cleanup-inner:2",
                "cleanup-outer:2",
            ),
            log,
        )

        // Further writes after dispose must not re-run effect.
        s.value = 3
        assertEquals(6, log.size)
    }

    @Test
    fun `dispose is idempotent`() {
        val s = signal(0)
        var cleanups = 0

        val handle = effect {
            val _ = s.value
            onDispose { cleanups++ }
        }

        handle.dispose()
        handle.dispose()
        assertEquals(1, cleanups)

        s.value = 1
        assertEquals(1, cleanups)
    }

    @Test
    fun `effect throwing on initial run disposes cleanly`() {
        val s = signal(0)
        var runs = 0

        assertFailsWith<IllegalArgumentException> {
            val _ = effect {
                val _ = s.value
                runs++
                throw IllegalArgumentException("boom")
            }
        }
        assertEquals(1, runs)

        // Failed initial effect must not stay subscribed.
        s.value = 1
        assertEquals(1, runs)
    }

    @Test
    fun `effect can dispose itself during execution`() {
        val s = signal(0)
        var runs = 0
        var cleanups = 0
        var handle: Disposable? = null

        handle = effect {
            val current = s.value
            runs++
            onDispose { cleanups++ }
            if (current == 1) {
                handle?.dispose()
            }
        }

        assertEquals(1, runs)
        assertEquals(0, cleanups)

        // Rerun triggers old cleanup (1), self-disposes mid-run, then runs new cleanup (2).
        s.value = 1
        assertEquals(2, runs)
        assertEquals(2, cleanups)

        // Fully unsubscribed after self-disposal.
        s.value = 2
        assertEquals(2, runs)
        assertEquals(2, cleanups)
    }

    @Test
    fun `throwing onDispose still runs remaining LIFO cleanups`() {
        var outerCleaned = false
        val dispose = effect {
            onDispose { outerCleaned = true }
            onDispose { throw IllegalStateException("inner cleanup failed") }
        }

        assertFailsWith<IllegalStateException> {
            dispose.dispose()
        }
        assertTrue(outerCleaned)
    }

    @Test
    fun `effect detects infinite write cycle`() {
        val s = signal(0)
        var dispose: Disposable? = null

        assertFailsWith<IllegalStateException> {
            dispose = effect {
                s.value = s.value + 1
            }
        }
        dispose?.dispose()
    }

    @Test
    fun `nested effect cleans up cleanly via outer onDispose`() {
        val outer = signal(1)
        val inner = signal("a")
        val log = mutableListOf<String>()

        val disposeOuter = effect {
            val o = outer.value
            val disposeInner = effect {
                log.add("$o:${inner.value}")
            }
            onDispose { disposeInner.dispose() }
        }

        assertEquals(listOf("1:a"), log)

        inner.value = "b"
        assertEquals(listOf("1:a", "1:b"), log)

        // Outer rerun disposes old inner effect before starting new one.
        outer.value = 2
        assertEquals(listOf("1:a", "1:b", "2:b"), log)

        inner.value = "c"
        assertEquals(listOf("1:a", "1:b", "2:b", "2:c"), log)

        disposeOuter.dispose()
        inner.value = "d"
        assertEquals(listOf("1:a", "1:b", "2:b", "2:c"), log)
    }
}
