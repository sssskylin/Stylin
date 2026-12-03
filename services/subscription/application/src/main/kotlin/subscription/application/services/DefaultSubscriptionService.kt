package subscription.application.services

import subscription.application.contracts.EntitlementService
import subscription.application.contracts.SubscriptionService
import subscription.application.contracts.dto.SubscriptionDto
import subscription.application.contracts.mapping.SubscriptionMapper
import subscription.application.contracts.requests.ProviderEventRequest
import subscription.domain.Plan
import subscription.domain.PlanLimits
import subscription.domain.Subscription
import subscription.domain.SubscriptionStatus
import subscription.domain.exceptions.InvalidSubscriptionDataException
import subscription.domain.exceptions.PlanLimitExceededException
import subscription.infrastructure.abstractions.SubscriptionRepository
import subscription.infrastructure.abstractions.TransactionRunner
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

class DefaultSubscriptionService(
    private val subscriptions: SubscriptionRepository,
    private val tx: TransactionRunner,
    private val clock: Clock,
    private val mapper: SubscriptionMapper,
    private val ids: () -> UUID = UUID::randomUUID,
) : SubscriptionService, EntitlementService {

    override fun getSubscription(userId: UUID): SubscriptionDto = tx.inTransaction {
        val subscription = subscriptions.findByUserId(userId)
        val now = clock.instant()
        val entitled = subscription?.isEntitled(now) == true
        mapper.toDto(effectivePlan(subscription, now), subscription, entitled)
    }

    override fun applyProviderEvent(req: ProviderEventRequest) {
        val plan = parseEnum<Plan>(req.plan, "plan")
        val status = parseEnum<SubscriptionStatus>(req.status, "status")
        val provider = req.provider.trim().ifBlank {
            throw InvalidSubscriptionDataException("Provider is required")
        }
        val periodEnd = req.currentPeriodEnd?.let {
            try {
                Instant.parse(it)
            } catch (e: DateTimeParseException) {
                throw InvalidSubscriptionDataException("currentPeriodEnd must be an ISO-8601 instant")
            }
        }

        tx.inTransaction {
            val existing = subscriptions.findByUserId(req.userId)
            subscriptions.save(
                Subscription(
                    id = existing?.id ?: ids(),
                    userId = req.userId,
                    plan = plan,
                    status = status,
                    provider = provider,
                    providerSubscriptionId = req.providerSubscriptionId?.trim()?.ifBlank { null },
                    currentPeriodEnd = periodEnd,
                )
            )
        }
    }

    override fun purgeUser(userId: UUID) = tx.inTransaction { subscriptions.deleteByUserId(userId) }

    override fun planOf(userId: UUID): Plan = tx.inTransaction {
        effectivePlan(subscriptions.findByUserId(userId), clock.instant())
    }

    override fun limitsOf(userId: UUID): PlanLimits = planOf(userId).limits

    override fun requireItemSlot(userId: UUID, currentItems: Int) {
        val max = limitsOf(userId).maxItems
        if (currentItems >= max) throw PlanLimitExceededException("items", max)
    }

    override fun requireOutfitSlot(userId: UUID, currentOutfits: Int) {
        val max = limitsOf(userId).maxOutfits
        if (currentOutfits >= max) throw PlanLimitExceededException("outfits", max)
    }

    private fun effectivePlan(subscription: Subscription?, now: Instant): Plan =
        if (subscription != null && subscription.isEntitled(now)) subscription.plan else Plan.FREE

    private inline fun <reified E : Enum<E>> parseEnum(raw: String, field: String): E =
        enumValues<E>().firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
            ?: throw InvalidSubscriptionDataException("Unknown $field: $raw")
}
