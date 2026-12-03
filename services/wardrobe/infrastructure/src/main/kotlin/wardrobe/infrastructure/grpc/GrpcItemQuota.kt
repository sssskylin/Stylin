package wardrobe.infrastructure.grpc

import common.errors.DependencyUnavailableException
import common.grpc.remoteBlocking
import io.github.oshai.kotlinlogging.KotlinLogging
import stylin.proto.subscription.GetLimitsRequest
import stylin.proto.subscription.SubscriptionServiceGrpc
import wardrobe.infrastructure.abstractions.ItemQuota
import java.util.UUID
import java.util.concurrent.TimeUnit

class GrpcItemQuota(
    private val stub: SubscriptionServiceGrpc.SubscriptionServiceBlockingStub,
    private val timeoutMs: Long = 1_500,
    private val attempts: Int = 2,
) : ItemQuota {

    private val log = KotlinLogging.logger {}

    private companion object {
        const val FREE_MAX_ITEMS = 30
    }

    override fun maxItems(userId: UUID): Int =
        try {
            val request = GetLimitsRequest.newBuilder().setUserId(userId.toString()).build()
            val reply = remoteBlocking("subscription", timeoutMs, attempts) { ms ->
                stub.withDeadlineAfter(ms, TimeUnit.MILLISECONDS).getLimits(request)
            }
            if (reply.hasMaxItems()) reply.maxItems else Int.MAX_VALUE
        } catch (e: DependencyUnavailableException) {
            log.warn(e) { "Subscription service unavailable, falling back to FREE item limit" }
            FREE_MAX_ITEMS
        }
}
