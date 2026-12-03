package common.grpc

import io.grpc.Server
import io.grpc.health.v1.HealthCheckResponse.ServingStatus
import io.grpc.protobuf.services.HealthStatusManager
import org.slf4j.LoggerFactory
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * Starts the server and installs the graceful shutdown sequence:
 * 1. report NOT_SERVING and stop accepting new calls, wait for running calls up to [grace];
 * 2. run [shutdownSteps] in the given order (consumers, outbox, clients, pools, ...).
 */
fun runGrpcServer(
    name: String,
    server: Server,
    health: HealthStatusManager,
    grace: Duration,
    start: () -> Unit = {},
    shutdownSteps: List<Pair<String, () -> Unit>>,
) {
    val log = LoggerFactory.getLogger(name)
    Runtime.getRuntime().addShutdownHook(
        Thread {
            log.info("Shutting down")
            health.setStatus("", ServingStatus.NOT_SERVING)
            server.shutdown()
            if (!server.awaitTermination(grace.toSeconds(), TimeUnit.SECONDS)) {
                log.warn("gRPC calls did not finish in {}, forcing", grace)
                server.shutdownNow()
            }
            shutdownSteps.forEach { (step, action) ->
                runCatching(action).onFailure { log.warn("Shutdown step '{}' failed", step, it) }
            }
            log.info("Stopped")
        },
    )
    start()
    server.start()
    health.setStatus("", ServingStatus.SERVING)
    log.info("{} listening on gRPC port {}", name, server.port)
    server.awaitTermination()
}
