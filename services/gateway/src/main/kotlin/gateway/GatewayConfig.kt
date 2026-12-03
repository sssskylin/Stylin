package gateway

import common.config.Env
import java.time.Duration

data class JwtConfig(val secret: String, val issuer: String, val audience: String)

data class GatewayConfig(
    val port: Int,
    val jwt: JwtConfig,
    val usersTarget: String,
    val wardrobeTarget: String,
    val subscriptionTarget: String,
    val collageTarget: String,
    val webhookSecret: String,
    val shutdownGrace: Duration,
) {
    companion object {
        fun fromEnv(): GatewayConfig {
            val secret = Env.required("JWT_SECRET")
            require(secret.toByteArray().size >= 32) { "JWT_SECRET must be at least 32 bytes long" }
            return GatewayConfig(
                port = Env.int("PORT", 8080),
                jwt = JwtConfig(
                    secret = secret,
                    issuer = Env.optional("JWT_ISSUER") ?: "closet",
                    audience = Env.optional("JWT_AUDIENCE") ?: "closet-clients",
                ),
                usersTarget = Env.required("USERS_GRPC_TARGET"),
                wardrobeTarget = Env.required("WARDROBE_GRPC_TARGET"),
                subscriptionTarget = Env.required("SUBSCRIPTION_GRPC_TARGET"),
                collageTarget = Env.required("COLLAGE_GRPC_TARGET"),
                webhookSecret = Env.required("WEBHOOK_SECRET"),
                shutdownGrace = Duration.ofSeconds(Env.long("SHUTDOWN_GRACE_SECONDS", 25)),
            )
        }
    }
}
