package dev.marcellogalhardo.signals.core

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
                                dispose.close()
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

    @Test
    fun `concurrent subscribe and unsubscribe serialize onActive and onInactive without overlap`() {
        val inFlight = AtomicInteger(0)
        val maxInFlight = AtomicInteger(0)
        val transitions = Collections.synchronizedList(mutableListOf<Boolean>())
        val failure = AtomicReference<Throwable?>(null)

        val shared = signal(
            initialValue = 0,
            onActive = {
                val concurrent = inFlight.incrementAndGet()
                val _ = maxInFlight.accumulateAndGet(concurrent, ::maxOf)
                transitions.add(true)
                Thread.yield()
                val _ = inFlight.decrementAndGet()
            },
            onInactive = {
                val concurrent = inFlight.incrementAndGet()
                val _ = maxInFlight.accumulateAndGet(concurrent, ::maxOf)
                transitions.add(false)
                Thread.yield()
                val _ = inFlight.decrementAndGet()
            },
        )

        val threads = 8
        val iterations = 400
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
                            val d = shared.subscribe {}
                            Thread.yield()
                            d.close()
                        }
                    } catch (err: Throwable) {
                        val _ = failure.compareAndSet(null, err)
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

        assertNull(failure.get())
        // Callbacks must never execute concurrently across threads.
        assertEquals(1, maxInFlight.get())
        // Every active transition must alternate strictly with inactive and end inactive.
        assertTrue(transitions.isNotEmpty())
        assertEquals(0, transitions.size % 2)
        for (i in transitions.indices) {
            assertEquals(i % 2 == 0, transitions[i], "Out-of-order transition at index $i")
        }
    }

    @Test
    fun `onActive acquiring external user lock does not deadlock with graph operations`() {
        val userLock = Any()
        val failure = AtomicReference<Throwable?>(null)
        val shared = signal(
            initialValue = 0,
            onActive = {
                synchronized(userLock) {
                    value = peek() + 1
                }
            },
            onInactive = {
                synchronized(userLock) {
                    value = peek() + 1
                }
            },
        )

        val threads = 4
        val iterations = 250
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
                                // Thread acquires userLock FIRST, then mutates signal graph.
                                synchronized(userLock) {
                                    val d = shared.subscribe {}
                                    d.close()
                                }
                            } else {
                                // Thread triggers onActive/onInactive which acquires userLock.
                                val d = shared.subscribe {}
                                d.close()
                            }
                        }
                    } catch (err: Throwable) {
                        val _ = failure.compareAndSet(null, err)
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

        assertNull(failure.get())
    }
}
