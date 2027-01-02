package eu.kanade.tachiyomi.ui.reader.enhancement

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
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

    /**
     * Runs [block] at its turn. One that [isNearlyDone] isn't stopped for another any more.
     */
    suspend fun <T : Any> withTurn(
        priority: () -> Int,
        isNearlyDone: () -> Boolean = { false },
        block: suspend () -> T,
    ): T {
        while (true) {
            awaitTurn(priority)
            try {
                val result = runUntil(CHECK_INTERVAL, { isOutranked(priority) && !isNearlyDone() }, block)
                if (result != null) return result
            } finally {
                passOn()
            }
        }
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

/**
 * Runs [block], but stops it and returns null once [shouldStop], which is asked every [interval].
 */
internal suspend fun <T : Any> runUntil(interval: Duration, shouldStop: () -> Boolean, block: suspend () -> T): T? {
    val owner = Any()
    return try {
        coroutineScope {
            val watcher = launch {
                do {
                    delay(interval)
                } while (!shouldStop())
                throw StoppedException(owner)
            }
            block().also { watcher.cancel() }
        }
    } catch (e: StoppedException) {
        if (e.owner !== owner) throw e
        null
    }
}

private class StoppedException(val owner: Any) : Exception()

private val CHECK_INTERVAL = 200.milliseconds
