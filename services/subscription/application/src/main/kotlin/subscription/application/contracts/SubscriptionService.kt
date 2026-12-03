package subscription.application.contracts

import subscription.application.contracts.dto.SubscriptionDto
import subscription.application.contracts.requests.ProviderEventRequest
import java.util.UUID

interface SubscriptionService {
    fun getSubscription(userId: UUID): SubscriptionDto
    fun applyProviderEvent(req: ProviderEventRequest)
    fun purgeUser(userId: UUID)
}
