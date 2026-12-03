package gateway

import common.grpc.grpcStatusCode
import common.resilience.retrying
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.Status
import stylin.proto.collage.CollageServiceGrpcKt
import stylin.proto.subscription.SubscriptionServiceGrpcKt
import stylin.proto.users.UsersServiceGrpcKt
import stylin.proto.wardrobe.WardrobeServiceGrpcKt
import java.util.concurrent.TimeUnit

class Backends(config: GatewayConfig) : AutoCloseable {
    private val channels: List<ManagedChannel> = listOf(
        config.usersTarget, config.wardrobeTarget, config.subscriptionTarget, config.collageTarget,
    ).map { ManagedChannelBuilder.forTarget(it).usePlaintext().maxInboundMessageSize(MAX_MESSAGE_BYTES).build() }

    val users = UsersServiceGrpcKt.UsersServiceCoroutineStub(channels[0])
    val wardrobe = WardrobeServiceGrpcKt.WardrobeServiceCoroutineStub(channels[1])
    val subscription = SubscriptionServiceGrpcKt.SubscriptionServiceCoroutineStub(channels[2])
    val collage = CollageServiceGrpcKt.CollageServiceCoroutineStub(channels[3])

    override fun close() {
        channels.forEach { it.shutdown() }
        channels.forEach { it.awaitTermination(5, TimeUnit.SECONDS) }
    }

    companion object {
        const val READ_TIMEOUT_MS = 3_000L
        const val WRITE_TIMEOUT_MS = 5_000L
        const val UPLOAD_TIMEOUT_MS = 15_000L
        private const val MAX_MESSAGE_BYTES = 16 * 1024 * 1024
    }
}

suspend fun <T> read(block: suspend () -> T): T =
    retrying(
        attempts = 3,
        retryOn = { it.grpcStatusCode() in setOf(Status.Code.UNAVAILABLE, Status.Code.DEADLINE_EXCEEDED) },
    ) { block() }
