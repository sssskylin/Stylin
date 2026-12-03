package common.resilience

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.Duration
import kotlin.random.Random

/**
 * Retries [block] with exponential backoff and jitter. Cancellation is never retried.
 * The last failure is rethrown.
 */
suspend fun <T> retrying(
    attempts: Int,
    initialDelay: Duration = Duration.ofMillis(100),
    maxDelay: Duration = Duration.ofSeconds(2),
    retryOn: (Throwable) -> Boolean,
    block: suspend (attempt: Int) -> T,
): T {
    require(attempts >= 1) { "attempts must be >= 1" }
    var pause = initialDelay.toMillis().coerceAtLeast(1)
    var attempt = 0
    while (true) {
        try {
            return block(attempt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            attempt++
            if (attempt >= attempts || !retryOn(e)) throw e
        }
        delay(Random.nextLong(pause / 2 + 1, pause + 1))
        pause = (pause * 2).coerceAtMost(maxDelay.toMillis())
    }
}

/** Blocking twin of [retrying] for code that is not suspend (e.g. services that run inside a DB transaction). */
fun <T> retryingBlocking(
    attempts: Int,
    initialDelay: Duration = Duration.ofMillis(100),
    maxDelay: Duration = Duration.ofSeconds(2),
    retryOn: (Throwable) -> Boolean,
    block: () -> T,
): T {
    require(attempts >= 1) { "attempts must be >= 1" }
    var pause = initialDelay.toMillis().coerceAtLeast(1)
    var attempt = 0
    while (true) {
        try {
            return block()
        } catch (e: Throwable) {
            attempt++
            if (attempt >= attempts || !retryOn(e)) throw e
        }
        Thread.sleep(Random.nextLong(pause / 2 + 1, pause + 1))
        pause = (pause * 2).coerceAtMost(maxDelay.toMillis())
    }
}
