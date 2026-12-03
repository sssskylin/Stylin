package subscription.application.contracts.dto

import kotlinx.serialization.Serializable

@Serializable
data class SubscriptionDto(
    val plan: String,
    val status: String?,
    val entitled: Boolean,
    val currentPeriodEnd: String?,
    val limits: PlanLimitsDto,
)
