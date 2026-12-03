package subscription.domain

import java.util.UUID
import java.time.Instant

data class Subscription(
    val id: UUID,
    val userId: UUID,
    val plan: Plan,
    val status: SubscriptionStatus,
    val provider: String,
    val providerSubscriptionId: String?,
    val currentPeriodEnd: Instant?
) {
    fun isEntitled(now: Instant): Boolean =
        status in ENTITLED_STATUSES && currentPeriodEnd?.isAfter(now) == true

    private companion object {
        val ENTITLED_STATUSES = setOf(
            SubscriptionStatus.ACTIVE,
            SubscriptionStatus.TRIALING,
            SubscriptionStatus.PAST_DUE
        )
    }
}