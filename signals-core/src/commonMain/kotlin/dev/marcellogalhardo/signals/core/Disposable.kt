package dev.marcellogalhardo.signals.core

/**
 * Handle returned by [effect] and [Signal.subscribe] to stop reactive updates
 * and run registered teardown callbacks.
 */
public fun interface Disposable {
    /** Disposes effect or subscription. Safe to call multiple times. */
    public fun dispose()
}
