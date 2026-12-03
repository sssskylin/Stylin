package app

import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.path
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.slf4j.event.Level
import java.util.UUID

const val JWT_AUTH = "auth-jwt"

@OptIn(ExperimentalSerializationApi::class)
fun Application.installPlugins(config: AppConfig) {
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

    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
        )
    }

    install(Authentication) {
        jwtAuth(config.jwt)
    }
}
