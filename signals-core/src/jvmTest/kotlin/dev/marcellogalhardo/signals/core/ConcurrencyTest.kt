package dev.marcellogalhardo.signals.core

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConcurrencyTest {

    @Test
    fun `concurrent updates and computed reads stay consistent`() {
        val count = signal(0)
        val doubled = computed { count.value * 2 }
        val threads = 8
        val iterations = 1_000
        val pool = Executors.newFixedThreadPool(threads)
        val ready = CountDownLatch(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)

        try {
            repeat(threads) {
                val _ = pool.submit {
                    ready.countDown()
                    val _ = start.await(5, TimeUnit.SECONDS)
                    try {
                        repeat(iterations) {
                            count.update { it + 1 }
                            // Computed must always see even value (2 * count).
                            assertEquals(0, doubled.value % 2)
                        }
                    } finally {
                        done.countDown()
                    }
                }
            }

            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertTrue(done.await(15, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }

        assertEquals(threads * iterations, count.value)
        assertEquals(threads * iterations * 2, doubled.value)
    }

    @Test
    fun `concurrent batch writes and effect lifecycles stay consistent`() {
        val a = signal(0)
        val b = signal(0)
        val threads = 6
        val iterations = 500
        val pool = Executors.newFixedThreadPool(threads)
        val ready = CountDownLatch(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)

        try {
            repeat(threads) { id ->
                val _ = pool.submit {
                    ready.countDown()
                    val _ = start.await(5, TimeUnit.SECONDS)
                    try {
                        repeat(iterations) {
                            if (id % 2 == 0) {
                                // Paired writes inside batch must never expose mismatched (a != b).
                                batch {
                                    a.update { it + 1 }
                                    b.update { it + 1 }
                                }
                            } else {
                                val dispose = effect {
                                    assertEquals(a.value, b.value)
                                }
                                dispose.dispose()
                            }
                        }
                    } finally {
                        done.countDown()
                    }
                }
            }

            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertTrue(done.await(15, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }

        val writerThreads = threads / 2
        assertEquals(writerThreads * iterations, a.value)
        assertEquals(writerThreads * iterations, b.value)
    }
}
