package gateway

import com.google.protobuf.Message
import com.google.protobuf.MessageOrBuilder
import com.google.protobuf.util.JsonFormat
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveText
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import io.ktor.server.response.respondText

private val parser = JsonFormat.parser().ignoringUnknownFields()
private val printer = JsonFormat.printer().omittingInsignificantWhitespace().alwaysPrintFieldsWithNoPresence()

suspend fun <B : Message.Builder> ApplicationCall.receiveProto(builder: B): B {
    parser.merge(receiveText().ifBlank { "{}" }, builder)
    return builder
}

suspend fun ApplicationCall.respondProto(message: MessageOrBuilder, status: HttpStatusCode = HttpStatusCode.OK) =
    respondText(printer.print(message), ContentType.Application.Json, status)

suspend fun ApplicationCall.respondError(status: HttpStatusCode, code: String, message: String) =
    respondText(
        buildJsonObject {
            put("code", code)
            put("message", message)
        }.toString(),
        ContentType.Application.Json,
        status,
    )
