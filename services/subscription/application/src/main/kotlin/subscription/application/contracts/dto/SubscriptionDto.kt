package subscription.application.contracts.dto


data class SubscriptionDto(
    val plan: String,
    val status: String?,
    val entitled: Boolean,
    val currentPeriodEnd: String?,
    val limits: PlanLimitsDto,
)
