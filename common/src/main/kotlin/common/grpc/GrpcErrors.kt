package common.grpc

import common.errors.DependencyFailedException
import common.errors.DependencyUnavailableException
import io.github.oshai.kotlinlogging.KLogger
import io.grpc.Metadata
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import kotlinx.coroutines.CancellationException

val ERROR_CODE_KEY: Metadata.Key<String> = Metadata.Key.of("x-error-code", Metadata.ASCII_STRING_MARSHALLER)

/** A gRPC error that carries a machine-readable application code in trailing metadata (read by the gateway). */
fun statusError(status: Status, errorCode: String, message: String, cause: Throwable? = null): StatusException =
    status.withDescription(message).withCause(cause).asException(Metadata().apply { put(ERROR_CODE_KEY, errorCode) })

fun Throwable.grpcErrorCode(): String? = Status.trailersFromThrowable(this)?.get(ERROR_CODE_KEY)

fun Throwable.grpcStatusCode(): Status.Code? = when (this) {
    is StatusException -> status.code
    is StatusRuntimeException -> status.code
    else -> null
}

private fun dependencyStatus(e: Throwable): StatusException? = when (e) {
    is DependencyUnavailableException ->
        statusError(Status.UNAVAILABLE, "dependency_unavailable", "Service temporarily unavailable", e)
    is DependencyFailedException ->
        statusError(Status.INTERNAL, "dependency_failed", "Upstream service error", e)
    else -> null
}

/**
 * Wraps a gRPC handler: domain exceptions are translated by [mapError], dependency failures get standard statuses,
 * everything else becomes INTERNAL without leaking details.
 */
suspend fun <T> grpcCall(log: KLogger, mapError: (Exception) -> StatusException?, block: suspend () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: StatusException) {
        throw e
    } catch (e: StatusRuntimeException) {
        throw e
    } catch (e: Exception) {
        throw mapError(e) ?: dependencyStatus(e) ?: run {
            log.error(e) { "Unhandled error in gRPC handler" }
            statusError(Status.INTERNAL, "internal_error", "Internal server error")
        }
    }
