package subscription.application.contracts.requests

import java.util.UUID

data class ProviderEventRequest(
    val userId: UUID,
    val plan: String,
    val status: String,
    val provider: String,
    val providerSubscriptionId: String?,
    val currentPeriodEnd: String?,
)
