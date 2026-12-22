package dev.marcellogalhardo.signals.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignalScopeTest {

    @Test
    fun `close disposes all effects owned by scope`() {
        val scope = SignalScope()
        val count = signal(0)
        val seen = mutableListOf<Int>()

        scope.effect { seen.add(count.value) }
        assertEquals(listOf(0), seen)

        count.value = 1
        assertEquals(listOf(0, 1), seen)
        assertFalse(scope.isClosed)

        scope.close()
        assertTrue(scope.isClosed)

        count.value = 2
        assertEquals(listOf(0, 1), seen)
    }

    @Test
    fun `close disposes resources in reverse registration order`() {
        val scope = SignalScope()
        val closedOrder = mutableListOf<String>()

        scope.addCloseable(AutoCloseable { closedOrder.add("first") })
        scope.effect { onClose { closedOrder.add("second") } }
        scope.addCloseable(AutoCloseable { closedOrder.add("third") })

        scope.close()
        assertEquals(listOf("third", "second", "first"), closedOrder)
    }

    @Test
    fun `nested models close automatically with parent scope`() {
        class ChildModel : AutoCloseable {
            private val scope = SignalScope()
            val items = signal(listOf("a"))
            var effectRuns = 0
            var lastSize = 0

            init {
                scope.effect {
                    effectRuns++
                    lastSize = items.value.size
                }
            }

            override fun close() = scope.close()
        }

        class ParentModel : AutoCloseable {
            private val scope = SignalScope()
            val child = scope.addCloseable(ChildModel())
            val total = computed { child.items.value.size }
            var parentRuns = 0
            var lastTotal = 0

            init {
                scope.effect {
                    parentRuns++
                    lastTotal = total.value
                }
            }

            override fun close() = scope.close()
        }

        val parent = ParentModel()
        assertEquals(1, parent.child.effectRuns)
        assertEquals(1, parent.child.lastSize)
        assertEquals(1, parent.parentRuns)
        assertEquals(1, parent.lastTotal)

        parent.child.items.value = listOf("a", "b")
        assertEquals(2, parent.child.effectRuns)
        assertEquals(2, parent.child.lastSize)
        assertEquals(2, parent.parentRuns)
        assertEquals(2, parent.lastTotal)

        parent.close()

        // Both parent and nested child effects stop reacting after parent.close().
        parent.child.items.value = listOf("a", "b", "c")
        assertEquals(2, parent.child.effectRuns)
        assertEquals(2, parent.parentRuns)
    }

    @Test
    fun `addCloseable after close immediately closes resource`() {
        val scope = SignalScope()
        scope.close()

        var closed = false
        val resource = AutoCloseable { closed = true }
        val returned = scope.addCloseable(resource)

        assertEquals(resource, returned)
        assertTrue(closed)
    }

    @Test
    fun `effect after close does not execute block`() {
        val scope = SignalScope()
        scope.close()

        var ran = false
        val handle = scope.effect { ran = true }
        handle.close()

        assertFalse(ran)
    }

    @Test
    fun `close is idempotent`() {
        val scope = SignalScope()
        var closeCount = 0
        scope.addCloseable(AutoCloseable { closeCount++ })

        scope.close()
        scope.close()

        assertEquals(1, closeCount)
    }

    @Test
    fun `addCloseable deduplicates repeat registrations`() {
        val scope = SignalScope()
        var closeCount = 0
        val resource = AutoCloseable { closeCount++ }

        scope.addCloseable(resource)
        scope.addCloseable(resource)
        scope.close()

        assertEquals(1, closeCount)
    }

    @Test
    fun `vararg constructor links child scopes and closes in reverse order`() {
        val closedOrder = mutableListOf<String>()
        val childA = SignalScope(AutoCloseable { closedOrder.add("A") })
        val childB = SignalScope(AutoCloseable { closedOrder.add("B") })
        val shared = AutoCloseable { closedOrder.add("shared") }

        val parent = SignalScope(childA, shared, childB, shared)
        parent.close()

        // Duplicate 'shared' deduplicated; remaining items close in LIFO order.
        assertTrue(childA.isClosed)
        assertTrue(childB.isClosed)
        assertEquals(listOf("B", "shared", "A"), closedOrder)
    }

    @Test
    fun `fixed arity constructors register 1 2 and 3 closeables in LIFO order`() {
        val order1 = mutableListOf<String>()
        SignalScope(AutoCloseable { order1.add("1") }).close()
        assertEquals(listOf("1"), order1)

        val order2 = mutableListOf<String>()
        SignalScope(
            AutoCloseable { order2.add("1") },
            AutoCloseable { order2.add("2") },
        ).close()
        assertEquals(listOf("2", "1"), order2)

        val order3 = mutableListOf<String>()
        SignalScope(
            AutoCloseable { order3.add("1") },
            AutoCloseable { order3.add("2") },
            AutoCloseable { order3.add("3") },
        ).close()
        assertEquals(listOf("3", "2", "1"), order3)
    }

    @Test
    fun `close still disposes remaining resources if one throws and rethrows first error`() {
        val scope = SignalScope()
        val order = mutableListOf<String>()

        scope.addCloseable(AutoCloseable { order.add("first") })
        scope.addCloseable(
            AutoCloseable {
                order.add("second-throws")
                throw IllegalStateException("second failed")
            },
        )
        scope.addCloseable(
            AutoCloseable {
                order.add("third-throws")
                throw IllegalArgumentException("third failed")
            },
        )

        val err = assertFailsWith<IllegalArgumentException> {
            scope.close()
        }
        assertEquals("third failed", err.message)
        assertEquals(listOf("third-throws", "second-throws", "first"), order)
    }
}
