package dev.marcellogalhardo.signals.compose

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/** Minimal headless Compose runtime harness for JVM unit tests. */
internal class CompositionHarness(
    private val composition: Composition,
    private val clock: BroadcastFrameClock,
    private var frameTimeNanos: Long = 0L,
) {
    suspend fun setContent(content: @Composable () -> Unit) {
        composition.setContent(content)
        advanceFrame()
    }

    suspend fun advanceFrame() {
        Snapshot.sendApplyNotifications()
        yield()
        frameTimeNanos += 16_000_000L
        clock.sendFrame(frameTimeNanos)
        yield()
    }

    fun dispose() {
        composition.dispose()
    }
}

private class EmptyApplier : AbstractApplier<Unit>(Unit) {
    override fun insertBottomUp(index: Int, instance: Unit) = Unit
    override fun insertTopDown(index: Int, instance: Unit) = Unit
    override fun move(from: Int, to: Int, count: Int) = Unit
    override fun remove(index: Int, count: Int) = Unit
    override fun onClear() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun runCompositionTest(block: suspend CompositionHarness.() -> Unit) = runBlocking {
    val clock = BroadcastFrameClock()
    val recomposer = Recomposer(coroutineContext + clock)
    val recomposerJob = launch(clock, start = CoroutineStart.UNDISPATCHED) {
        recomposer.runRecomposeAndApplyChanges()
    }
    val composition = Composition(EmptyApplier(), recomposer)
    val harness = CompositionHarness(composition, clock)
    try {
        harness.block()
    } finally {
        composition.dispose()
        recomposer.close()
        recomposerJob.cancel()
    }
}
