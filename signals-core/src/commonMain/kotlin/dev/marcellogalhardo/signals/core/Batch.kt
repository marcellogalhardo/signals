package dev.marcellogalhardo.signals.core

import kotlinx.atomicfu.locks.synchronized

/**
 * Groups multiple signal writes inside [block] into single notification wave.
 *
 * Effects wait until outermost [batch] exits. Nested [batch] calls flatten cleanly.
 * Reading [computed] inside [batch] still returns up-to-date value.
 */
public fun <T> batch(block: () -> T): T = synchronized(graphLock) {
    startBatch()
    try {
        block()
    } finally {
        endBatch()
    }
}

/**
 * Executes [block] without subscribing active [computed] or [effect] to signals read inside it.
 */
public fun <T> untracked(block: () -> T): T = synchronized(graphLock) {
    val prevContext = evalContext
    evalContext = null
    try {
        block()
    } finally {
        evalContext = prevContext
    }
}

/**
 * Runs [block] inside [batch] and [untracked], matching Preact Signals `action`.
 *
 * Groups multiple signal writes into one notification wave while preventing signal reads
 * inside [block] from subscribing an active [computed] or [effect].
 */
public fun <T> action(block: () -> T): T = batch { untracked(block) }
