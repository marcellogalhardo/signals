package dev.marcellogalhardo.signals.core

/**
 * Convenience base class over [SignalScope] for stateful models that own [effect]s and child
 * [AutoCloseable] resources.
 *
 * Prefer composing [SignalScope] directly when your class already has a superclass or needs custom
 * ownership rules. Marks [close] `final` so subclasses cannot accidentally skip teardown; register
 * child models or resources via constructor arguments or [addCloseable].
 *
 * Unlike Preact Signals `createModel`, Kotlin cannot auto-wrap methods on a class; wrap
 * state-mutating methods in [action] so multiple writes batch and reads stay untracked.
 */
public abstract class SignalModel : AutoCloseable {

    private val scope: SignalScope

    protected constructor() {
        scope = SignalScope()
    }

    protected constructor(closeable1: AutoCloseable) {
        scope = SignalScope(closeable1)
    }

    protected constructor(closeable1: AutoCloseable, closeable2: AutoCloseable) {
        scope = SignalScope(closeable1, closeable2)
    }

    protected constructor(
        closeable1: AutoCloseable,
        closeable2: AutoCloseable,
        closeable3: AutoCloseable,
    ) {
        scope = SignalScope(closeable1, closeable2, closeable3)
    }

    protected constructor(vararg closeables: AutoCloseable) {
        scope = SignalScope(*closeables)
    }

    /**
     * Registers [closeable] to be closed when this model closes, and returns it.
     *
     * If this model is already closed, [closeable] is closed immediately.
     */
    @IgnorableReturnValue
    protected fun <T : AutoCloseable> addCloseable(closeable: T): T =
        scope.addCloseable(closeable)

    /**
     * Creates an [effect] owned by this model and returns its handle.
     *
     * If this model is already closed, [block] is not executed and a no-op [AutoCloseable] is
     * returned.
     */
    @IgnorableReturnValue
    protected fun effect(block: EffectScope.() -> Unit): AutoCloseable =
        scope.effect(block)

    /**
     * Closes this model and all registered resources in reverse registration order (LIFO).
     * Subsequent calls are no-ops.
     */
    public final override fun close() {
        scope.close()
    }
}
