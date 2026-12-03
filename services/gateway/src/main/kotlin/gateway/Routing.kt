package gateway

import io.ktor.server.application.Application
import io.ktor.server.auth.authenticate
import io.ktor.http.ContentType
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing

fun Application.configureRouting(backends: Backends, config: GatewayConfig) {
    routing {
        get("/health") { call.respondText("""{"status":"ok"}""", ContentType.Application.Json) }
        subscriptionWebhookRoute(backends, config.webhookSecret)

        route("/api/v1") {
            authRoutes(backends)
            authenticate(JWT_AUTH) {
                userRoutes(backends)
                boardRoutes(backends)
                itemRoutes(backends)
                collageRoutes(backends)
                subscriptionRoutes(backends)
            }
        }
    }
}
