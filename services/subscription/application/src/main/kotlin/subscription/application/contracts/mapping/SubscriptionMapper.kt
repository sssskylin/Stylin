package subscription.application.contracts.mapping

import subscription.application.contracts.dto.PlanLimitsDto
import subscription.application.contracts.dto.SubscriptionDto
import subscription.domain.Plan
import subscription.domain.PlanLimits
import subscription.domain.Subscription

class SubscriptionMapper {

    fun toDto(effectivePlan: Plan, subscription: Subscription?, entitled: Boolean) =
        SubscriptionDto(
            plan = effectivePlan.name,
            status = subscription?.status?.name,
            entitled = entitled,
            currentPeriodEnd = subscription?.currentPeriodEnd?.toString(),
            limits = toLimitsDto(effectivePlan.limits),
        )

    fun toLimitsDto(limits: PlanLimits) = PlanLimitsDto(
        maxItems = limits.maxItems.takeUnless { it == Int.MAX_VALUE },
        maxOutfits = limits.maxOutfits.takeUnless { it == Int.MAX_VALUE },
    )
}
