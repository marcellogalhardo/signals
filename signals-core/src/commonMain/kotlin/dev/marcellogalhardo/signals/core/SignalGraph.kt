package dev.marcellogalhardo.signals.core

import kotlinx.atomicfu.locks.SynchronizedObject

// Bitflags shared across ComputedImpl and EffectImpl (mirrors Preact Signals).
internal const val RUNNING: Int = 1 shl 0
internal const val NOTIFIED: Int = 1 shl 1
internal const val OUTDATED: Int = 1 shl 2
internal const val DISPOSED: Int = 1 shl 3
internal const val HAS_ERROR: Int = 1 shl 4
internal const val TRACKING: Int = 1 shl 5

private const val MAX_BATCH_ITERATIONS: Int = 100

/** Coarse reentrant lock protecting graph topology and batch/evaluation state. */
internal val graphLock = SynchronizedObject()

/** Currently evaluating computed or effect collecting dependencies. */
internal var evalContext: Subscriber? = null

/** Singly-linked queue of dirty effects waiting for outermost batch to end. */
internal var batchedEffect: EffectImpl? = null

/** Nesting depth of active batches. Effects flush when depth drops from 1 to 0. */
private var batchDepth: Int = 0

/** Counts consecutive flush passes inside [endBatch] to catch infinite effect loops. */
private var batchIteration: Int = 0

/**
 * Monotonic counter bumped on every signal write that changes value.
 * Lets [ComputedImpl.refresh] skip upstream traversal in O(1) when nothing changed.
 */
internal var globalVersion: Int = 0

/**
 * Doubly-linked dependency edge connecting one [source] signal to one [target] subscriber.
 *
 * Lives in two lists simultaneously:
 * - [target]'s source list ([prevSource] / [nextSource]), ordered by read order.
 * - [source]'s target list ([prevTarget] / [nextTarget]), used for push notifications.
 *
 * Reused across re-evaluations for zero-allocation steady-state updates.
 */
internal class LinkNode(
    val source: SignalNode,
    val target: Subscriber,
    var version: Int,
    var prevSource: LinkNode? = null,
    var nextSource: LinkNode? = null,
    var prevTarget: LinkNode? = null,
    var nextTarget: LinkNode? = null,
    var rollbackNode: LinkNode? = null,
)

/**
 * Internal base for reactive sources ([SignalImpl] and [ComputedImpl]).
 */
internal abstract class SignalNode {
    /** Monotonic version bumped whenever this node's value changes. */
    var version: Int = 0

    /**
     * Fast-path pointer to active [LinkNode] for current [evalContext].
     * Saved/restored via [LinkNode.rollbackNode] across nested evaluations.
     */
    var node: LinkNode? = null

    /** Head of doubly-linked list of downstream subscribers currently tracking this node. */
    var targets: LinkNode? = null

    /** Ensures value is fresh before downstream reads [version]. Returns false on cycle. */
    open fun refresh(): Boolean = true

    /** Prepends [node] to this source's downstream subscriber list if not already attached. */
    open fun subscribeNode(node: LinkNode) {
        if (targets !== node && node.prevTarget == null) {
            node.nextTarget = targets
            targets?.prevTarget = node
            targets = node
        }
    }

    /** Unlinks [node] from this source's downstream subscriber list in O(1). */
    open fun unsubscribeNode(node: LinkNode) {
        if (targets == null) return
        val prev = node.prevTarget
        val next = node.nextTarget
        if (prev != null) {
            prev.nextTarget = next
            node.prevTarget = null
        }
        if (next != null) {
            next.prevTarget = prev
            node.nextTarget = null
        }
        if (node === targets) {
            targets = next
        }
    }
}

/**
 * Internal contract for reactive consumers ([ComputedImpl] and [EffectImpl]).
 */
internal interface Subscriber {
    /** Bitmask of [RUNNING], [NOTIFIED], [OUTDATED], [DISPOSED], [HAS_ERROR], and [TRACKING]. */
    var flags: Int

    /**
     * Points to HEAD of source list between evaluations, and moves to TAIL while
     * [prepareSources]..[cleanupSources] runs so newly read sources append in O(1).
     */
    var sources: LinkNode?

    /** Notifies subscriber that an upstream source may have changed. */
    fun notifyChange()
}

/** Increments active batch nesting depth; must be paired with [endBatch]. */
internal fun startBatch() {
    batchDepth++
}

/** Decrements batch depth and flushes queued [batchedEffect]s when outermost batch exits. */
internal fun endBatch() {
    if (batchDepth > 1) {
        batchDepth--
        return
    }

    var error: Throwable? = null
    var hasError = false

    while (batchedEffect != null) {
        var effect = batchedEffect
        batchedEffect = null
        batchIteration++

        if (batchIteration > MAX_BATCH_ITERATIONS) {
            // Clear pending queue before throwing so subsequent graph operations stay usable.
            while (effect != null) {
                val next = effect.nextBatchedEffect
                effect.nextBatchedEffect = null
                effect.flags = effect.flags and NOTIFIED.inv()
                effect = next
            }
            batchIteration = 0
            batchDepth = 0
            throw IllegalStateException("Cycle detected")
        }

        while (effect != null) {
            val next = effect.nextBatchedEffect
            effect.nextBatchedEffect = null
            effect.flags = effect.flags and NOTIFIED.inv()

            if ((effect.flags and DISPOSED) == 0 && needsToRecompute(effect)) {
                try {
                    effect.callback()
                } catch (err: Throwable) {
                    if (!hasError) {
                        error = err
                        hasError = true
                    }
                }
            }
            effect = next
        }
    }

    batchIteration = 0
    batchDepth--

    if (hasError) {
        throw error!!
    }
}

/**
 * Records dependency from [source] to active [evalContext], reusing existing [LinkNode]
 * when [source] was already tracked in previous evaluation.
 */
internal fun addDependency(source: SignalNode): LinkNode? {
    val context = evalContext ?: return null

    var node = source.node
    if (node == null || node.target !== context) {
        node = LinkNode(
            source = source,
            target = context,
            version = 0,
            prevSource = context.sources,
            rollbackNode = node,
        )
        context.sources?.nextSource = node
        context.sources = node
        source.node = node

        if ((context.flags and TRACKING) != 0) {
            source.subscribeNode(node)
        }
        return node
    } else if (node.version == -1) {
        // Re-read existing dependency: mark active and move to tail to preserve read order.
        node.version = 0
        val next = node.nextSource
        if (next != null) {
            next.prevSource = node.prevSource
            node.prevSource?.nextSource = next

            node.prevSource = context.sources
            node.nextSource = null
            context.sources!!.nextSource = node
            context.sources = node
        }
        return node
    }

    // Already read earlier in this same evaluation pass.
    return null
}

/**
 * Marks all current sources of [target] as stale (`version = -1`) and wires [SignalNode.node]
 * fast-path pointers before re-evaluation. Moves [Subscriber.sources] from head to tail.
 */
internal fun prepareSources(target: Subscriber) {
    var node = target.sources
    while (node != null) {
        val rollback = node.source.node
        if (rollback != null) {
            node.rollbackNode = rollback
        }
        node.source.node = node
        node.version = -1

        val next = node.nextSource
        if (next == null) {
            target.sources = node
            break
        }
        node = next
    }
}

/**
 * Prunes any sources still marked `-1` (not read during latest pass), restores
 * [SignalNode.node] rollback pointers, and resets [Subscriber.sources] to list head.
 */
internal fun cleanupSources(target: Subscriber) {
    var node = target.sources
    var head: LinkNode? = null

    while (node != null) {
        val prev = node.prevSource
        if (node.version == -1) {
            node.source.unsubscribeNode(node)
            prev?.nextSource = node.nextSource
            node.nextSource?.prevSource = prev
        } else {
            head = node
        }

        node.source.node = node.rollbackNode
        node.rollbackNode = null
        node = prev
    }

    target.sources = head
}

/**
 * Checks whether any upstream source changed version since [target] last evaluated.
 * Pulls upstream [ComputedImpl.refresh] lazily to guarantee glitch-free reads.
 */
internal fun needsToRecompute(target: Subscriber): Boolean {
    var node = target.sources
    while (node != null) {
        if (
            node.source.version != node.version ||
            !node.source.refresh() ||
            node.source.version != node.version
        ) {
            return true
        }
        node = node.nextSource
    }
    return false
}
