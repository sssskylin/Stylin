package gateway

import io.ktor.server.application.Application
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import org.slf4j.LoggerFactory

fun main() {
    val log = LoggerFactory.getLogger("gateway.Main")
    val config = GatewayConfig.fromEnv()
    val backends = Backends(config)

    val server = embeddedServer(Netty, port = config.port, host = "0.0.0.0") {
        module(config, backends)
    }

    Runtime.getRuntime().addShutdownHook(
        Thread {
            log.info("Shutting down")
            server.stop(gracePeriodMillis = 1_000, timeoutMillis = config.shutdownGrace.toMillis())
            backends.close()
            log.info("Stopped")
        },
    )

    log.info("Starting on port {}", config.port)
    server.start(wait = true)
}

fun Application.module(config: GatewayConfig, backends: Backends) {
    installPlugins(config)
    installStatusPages()
    configureRouting(backends, config)
}
