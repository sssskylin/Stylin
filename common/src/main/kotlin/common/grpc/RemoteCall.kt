package common.grpc

import common.errors.DependencyFailedException
import common.errors.DependencyUnavailableException
import common.resilience.retrying
import common.resilience.retryingBlocking
import io.grpc.Status

private val RETRYABLE = setOf(Status.Code.UNAVAILABLE, Status.Code.DEADLINE_EXCEEDED)

private fun Throwable.retryable() = grpcStatusCode() in RETRYABLE

private fun translate(service: String, e: Throwable): Throwable =
    if (e.grpcStatusCode() == null) e else if (e.retryable()) DependencyUnavailableException(service, e) else DependencyFailedException(service, e)

/**
 * Runs an idempotent gRPC call with a per-attempt deadline; retries only UNAVAILABLE / DEADLINE_EXCEEDED.
 * Transport errors are turned into domain-neutral exceptions so upper layers never see gRPC types.
 */
suspend fun <T> remote(service: String, timeoutMs: Long, attempts: Int, call: suspend (deadlineMs: Long) -> T): T =
    try {
        retrying(attempts, retryOn = { it.retryable() }) { call(timeoutMs) }
    } catch (e: Exception) {
        throw translate(service, e)
    }

fun <T> remoteBlocking(service: String, timeoutMs: Long, attempts: Int, call: (deadlineMs: Long) -> T): T =
    try {
        retryingBlocking(attempts, retryOn = { it.retryable() }) { call(timeoutMs) }
    } catch (e: Exception) {
        throw translate(service, e)
    }
