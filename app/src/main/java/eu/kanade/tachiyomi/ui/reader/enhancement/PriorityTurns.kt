package eu.kanade.tachiyomi.ui.reader.enhancement

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Lets one caller run at a time, the one with the lowest priority value. Priorities are asked for again all the time,
 * so the order follows the reader: a caller that another has come before is stopped, and starts over at its next turn.
 */
class PriorityTurns {

    private class Waiter(val priority: () -> Int) {
        val turn = CompletableDeferred<Unit>()
    }

    // Guards itself and isTaken
    private val waiters = mutableListOf<Waiter>()
    private var isTaken = false

    suspend fun <T> withTurn(priority: () -> Int, block: suspend () -> T): T {
        while (true) {
            awaitTurn(priority)
            try {
                return runUntilOutranked(priority, block)
            } catch (_: OutrankedException) {
                continue
            } finally {
                passOn()
            }
        }
    }

    private suspend fun <T> runUntilOutranked(priority: () -> Int, block: suspend () -> T): T = coroutineScope {
        val watcher = launch {
            do {
                delay(CHECK_INTERVAL)
            } while (!isOutranked(priority))
            throw OutrankedException()
        }
        block().also { watcher.cancel() }
    }

    private fun isOutranked(priority: () -> Int): Boolean = synchronized(waiters) {
        val own = priority()
        waiters.any { it.priority() < own }
    }

    private suspend fun awaitTurn(priority: () -> Int) {
        val waiter = synchronized(waiters) {
            if (!isTaken) {
                isTaken = true
                return
            }
            Waiter(priority).also(waiters::add)
        }
        try {
            waiter.turn.await()
        } catch (e: CancellationException) {
            // The turn can arrive along with the cancellation
            val gotTurn = synchronized(waiters) { !waiters.remove(waiter) }
            if (gotTurn) passOn()
            throw e
        }
    }

    private fun passOn() {
        synchronized(waiters) {
            val next = waiters.minByOrNull { it.priority() }
            if (next == null) {
                isTaken = false
            } else {
                waiters.remove(next)
                next.turn.complete(Unit)
            }
        }
    }
}

private class OutrankedException : Exception()

private val CHECK_INTERVAL = 200.milliseconds
