package subscription.presentation

import common.grpc.grpcCall
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import stylin.proto.subscription.GetLimitsRequest
import stylin.proto.subscription.GetSubscriptionRequest
import stylin.proto.subscription.LimitsReply
import stylin.proto.subscription.ProviderEventReply
import stylin.proto.subscription.ProviderEventRequest
import stylin.proto.subscription.SubscriptionReply
import stylin.proto.subscription.SubscriptionServiceGrpcKt
import subscription.application.contracts.EntitlementService
import subscription.application.contracts.SubscriptionService
import subscription.application.contracts.dto.PlanLimitsDto
import subscription.application.contracts.requests.ProviderEventRequest as ProviderEventCommand
import subscription.domain.exceptions.InvalidSubscriptionDataException
import java.util.UUID

class SubscriptionGrpcService(
    private val subscriptions: SubscriptionService,
    private val entitlements: EntitlementService,
    private val dbDispatcher: CoroutineDispatcher,
) : SubscriptionServiceGrpcKt.SubscriptionServiceCoroutineImplBase() {

    private val log = KotlinLogging.logger {}

    override suspend fun getSubscription(request: GetSubscriptionRequest): SubscriptionReply = call {
        val dto = subscriptions.getSubscription(uuid(request.userId))
        SubscriptionReply.newBuilder()
            .setPlan(dto.plan)
            .setEntitled(dto.entitled)
            .setLimits(dto.limits.toProto())
            .apply {
                dto.status?.let { setStatus(it) }
                dto.currentPeriodEnd?.let { setCurrentPeriodEnd(it) }
            }
            .build()
    }

    override suspend fun getLimits(request: GetLimitsRequest): LimitsReply = call {
        val limits = entitlements.limitsOf(uuid(request.userId))
        LimitsReply.newBuilder()
            .apply {
                if (limits.maxItems != Int.MAX_VALUE) setMaxItems(limits.maxItems)
                if (limits.maxOutfits != Int.MAX_VALUE) setMaxOutfits(limits.maxOutfits)
            }
            .build()
    }

    override suspend fun applyProviderEvent(request: ProviderEventRequest): ProviderEventReply = call {
        subscriptions.applyProviderEvent(
            ProviderEventCommand(
                userId = uuid(request.userId),
                plan = request.plan,
                status = request.status,
                provider = request.provider,
                providerSubscriptionId = request.providerSubscriptionId.takeIf { request.hasProviderSubscriptionId() },
                currentPeriodEnd = request.currentPeriodEnd.takeIf { request.hasCurrentPeriodEnd() },
            ),
        )
        ProviderEventReply.getDefaultInstance()
    }

    private suspend fun <T> call(block: () -> T): T =
        grpcCall(log, ::mapSubscriptionError) { withContext(dbDispatcher) { block() } }

    private fun uuid(raw: String): UUID =
        runCatching { UUID.fromString(raw) }.getOrNull() ?: throw InvalidSubscriptionDataException("user_id must be a valid UUID")

    private fun PlanLimitsDto.toProto(): LimitsReply =
        LimitsReply.newBuilder().apply {
            maxItems?.let { setMaxItems(it) }
            maxOutfits?.let { setMaxOutfits(it) }
        }.build()
}
