package gateway

import io.ktor.http.HttpHeaders
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.request.path
import org.slf4j.event.Level
import java.util.UUID

fun Application.installPlugins(config: GatewayConfig) {
    install(CallId) {
        header(HttpHeaders.XRequestId)
        verify { it.isNotBlank() && it.length <= 100 }
        generate { UUID.randomUUID().toString() }
        replyToHeader(HttpHeaders.XRequestId)
    }
    install(CallLogging) {
        level = Level.INFO
        callIdMdc("call-id")
        filter { it.request.path().startsWith("/api") }
    }
    install(Authentication) {
        jwtAuth(config.jwt)
    }
}
