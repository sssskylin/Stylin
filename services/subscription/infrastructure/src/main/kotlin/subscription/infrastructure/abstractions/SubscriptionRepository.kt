package subscription.infrastructure.abstractions

import subscription.domain.Subscription
import java.util.UUID

interface SubscriptionRepository {

    fun save(subscription: Subscription)

    fun findByUserId(userId: UUID): Subscription?

    fun deleteByUserId(userId: UUID)
}
