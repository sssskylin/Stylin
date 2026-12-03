package gateway

import com.google.protobuf.InvalidProtocolBufferException
import common.grpc.grpcErrorCode
import common.grpc.grpcStatusCode
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.StatusRuntimeException
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.statuspages.StatusPages

fun Application.installStatusPages() {
    install(StatusPages) {
        exception<StatusException> { call, e -> call.respondGrpcError(e) }
        exception<StatusRuntimeException> { call, e -> call.respondGrpcError(e) }
        exception<InvalidProtocolBufferException> { call, _ ->
            call.respondError(HttpStatusCode.BadRequest, "malformed_request", "Malformed request body")
        }
        exception<BadRequestException> { call, e ->
            call.respondError(HttpStatusCode.BadRequest, "bad_request", e.message ?: "Bad request")
        }
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled error", cause)
            call.respondError(HttpStatusCode.InternalServerError, "internal_error", "Internal server error")
        }
    }
}

private val HTTP_OVERRIDES = mapOf(
    "image_too_large" to HttpStatusCode.PayloadTooLarge,
    "unsupported_image" to HttpStatusCode.UnsupportedMediaType,
    "storage_unavailable" to HttpStatusCode.BadGateway,
)

private suspend fun ApplicationCall.respondGrpcError(e: Throwable) {
    val status = Status.fromThrowable(e)
    val code = e.grpcErrorCode()
    val http = code?.let(HTTP_OVERRIDES::get) ?: when (e.grpcStatusCode()) {
        Status.Code.INVALID_ARGUMENT -> HttpStatusCode.UnprocessableEntity
        Status.Code.UNAUTHENTICATED -> HttpStatusCode.Unauthorized
        Status.Code.PERMISSION_DENIED, Status.Code.RESOURCE_EXHAUSTED -> HttpStatusCode.Forbidden
        Status.Code.NOT_FOUND -> HttpStatusCode.NotFound
        Status.Code.ALREADY_EXISTS, Status.Code.FAILED_PRECONDITION -> HttpStatusCode.Conflict
        Status.Code.UNAVAILABLE, Status.Code.DEADLINE_EXCEEDED -> HttpStatusCode.ServiceUnavailable
        else -> HttpStatusCode.InternalServerError
    }
    if (http.value >= 500) application.log.warn("Upstream call failed: {} ({})", status.code, code, e)
    val message = if (http.value >= 500) http.description else status.description ?: http.description
    respondError(http, code ?: http.description.lowercase().replace(' ', '_'), message)
}
