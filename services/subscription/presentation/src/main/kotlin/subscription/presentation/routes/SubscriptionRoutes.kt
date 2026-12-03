package subscription.presentation.routes

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import subscription.application.contracts.SubscriptionService
import subscription.application.contracts.requests.ProviderEventRequest
import subscription.presentation.WebhookAuthenticator
import subscription.presentation.io
import subscription.presentation.userId

fun Route.subscriptionRoutes(subscriptions: SubscriptionService) {
    route("/subscription") {
        get("/me") {
            val userId = call.userId
            call.respond(io { subscriptions.getSubscription(userId) })
        }
    }
}

fun Route.subscriptionWebhookRoutes(
    subscriptions: SubscriptionService,
    authenticator: WebhookAuthenticator,
) {
    post("/subscription/webhook") {
        if (!authenticator.isValid(call.request.header("X-Webhook-Secret"))) {
            call.respond(HttpStatusCode.Unauthorized)
            return@post
        }
        val body = call.receive<ProviderEventRequest>()
        io { subscriptions.applyProviderEvent(body) }
        call.respond(HttpStatusCode.NoContent)
    }
}
