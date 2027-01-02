package eu.kanade.tachiyomi.ui.reader.enhancement

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Lets one caller run at a time. The next is the one with the lowest priority value when the turn is passed on, so the
 * order follows the reader even while callers wait.
 */
class PriorityTurns {

    private class Waiter(val priority: () -> Int) {
        val turn = CompletableDeferred<Unit>()
    }

    // Guards itself and isTaken
    private val waiters = mutableListOf<Waiter>()
    private var isTaken = false

    suspend fun <T> withTurn(priority: () -> Int, block: suspend () -> T): T {
        awaitTurn(priority)
        try {
            return block()
        } finally {
            passOn()
        }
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
