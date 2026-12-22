package dev.marcellogalhardo.signals.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignalModelTest {

    @Test
    fun `model disposes effects and closeables on close`() {
        val closedOrder = mutableListOf<String>()

        class CounterModel : SignalModel() {
            val count = signal(0)
            val seen = mutableListOf<Int>()

            init {
                addCloseable(AutoCloseable { closedOrder.add("resource") })
                effect {
                    seen.add(count.value)
                    onClose { closedOrder.add("effect") }
                }
            }

            fun increment() = action { count.value += 1 }
        }

        val model = CounterModel()
        assertEquals(listOf(0), model.seen)

        model.increment()
        assertEquals(listOf(0, 1), model.seen)

        closedOrder.clear()
        model.close()
        // Calling close twice is idempotent.
        model.close()
        assertEquals(listOf("effect", "resource"), closedOrder)

        // Writes after close do not trigger disposed effects.
        model.increment()
        assertEquals(listOf(0, 1), model.seen)
    }

    @Test
    fun `nested models linked via constructor close with parent in LIFO order`() {
        val closedOrder = mutableListOf<String>()

        class ChildModel(val name: String) : SignalModel() {
            val count = signal(0)
            var runs = 0

            init {
                addCloseable(AutoCloseable { closedOrder.add(name) })
                effect {
                    runs++
                    val _ = count.value
                }
            }
        }

        class ParentModel(
            val a: ChildModel,
            val b: ChildModel,
            val c: ChildModel,
        ) : SignalModel(a, b, c) {
            val total = computed { a.count.value + b.count.value + c.count.value }
            var parentRuns = 0

            init {
                effect {
                    parentRuns++
                    val _ = total.value
                }
            }
        }

        val parent = ParentModel(ChildModel("a"), ChildModel("b"), ChildModel("c"))
        assertEquals(1, parent.parentRuns)

        parent.a.count.value = 2
        assertEquals(2, parent.total.value)
        assertEquals(2, parent.parentRuns)

        parent.close()
        assertEquals(listOf("c", "b", "a"), closedOrder)

        // Both parent and nested child effects stop reacting after parent.close().
        parent.a.count.value = 5
        assertEquals(2, parent.parentRuns)
        assertEquals(2, parent.a.runs)
    }

    @Test
    fun `addCloseable and effect after close clean up immediately`() {
        class LateModel : SignalModel() {
            fun registerLate(closeable: AutoCloseable) = addCloseable(closeable)
            fun startLateEffect(block: EffectScope.() -> Unit) = effect(block)
        }

        val model = LateModel()
        model.close()

        var closed = false
        val _ = model.registerLate(AutoCloseable { closed = true })
        assertTrue(closed)

        var ran = false
        val _ = model.startLateEffect { ran = true }
        assertFalse(ran)
    }

    @Test
    fun `model supports 1 2 and vararg constructors`() {
        val order = mutableListOf<String>()

        class OneArg(c1: AutoCloseable) : SignalModel(c1)
        class TwoArg(c1: AutoCloseable, c2: AutoCloseable) : SignalModel(c1, c2)
        class VarArg(vararg cs: AutoCloseable) : SignalModel(*cs)

        OneArg(AutoCloseable { order.add("1") }).close()
        assertEquals(listOf("1"), order)

        order.clear()
        TwoArg(
            AutoCloseable { order.add("1") },
            AutoCloseable { order.add("2") },
        ).close()
        assertEquals(listOf("2", "1"), order)

        order.clear()
        VarArg(
            AutoCloseable { order.add("1") },
            AutoCloseable { order.add("2") },
            AutoCloseable { order.add("3") },
            AutoCloseable { order.add("4") },
        ).close()
        assertEquals(listOf("4", "3", "2", "1"), order)
    }
}
