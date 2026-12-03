package subscription.application.contracts.dto

import kotlinx.serialization.Serializable

@Serializable
data class PlanLimitsDto(
    val maxItems: Int?,
    val maxOutfits: Int?,
)