package collage.infrastructure.grpc

import collage.infrastructure.abstractions.SubscriptionClient
import common.grpc.remote
import stylin.proto.subscription.GetLimitsRequest
import stylin.proto.subscription.SubscriptionServiceGrpcKt
import java.util.UUID
import java.util.concurrent.TimeUnit

class GrpcSubscriptionClient(
    private val stub: SubscriptionServiceGrpcKt.SubscriptionServiceCoroutineStub,
    private val timeoutMs: Long = 1_500,
    private val attempts: Int = 2,
) : SubscriptionClient {

    override suspend fun maxOutfits(userId: UUID): Int {
        val request = GetLimitsRequest.newBuilder().setUserId(userId.toString()).build()
        val reply = remote("subscription", timeoutMs, attempts) { ms ->
            stub.withDeadlineAfter(ms, TimeUnit.MILLISECONDS).getLimits(request)
        }
        return if (reply.hasMaxOutfits()) reply.maxOutfits else Int.MAX_VALUE
    }
}
