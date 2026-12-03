package subscription.infrastructure

import subscription.domain.Plan
import subscription.domain.Subscription
import subscription.domain.SubscriptionStatus
import subscription.infrastructure.abstractions.SubscriptionRepository
import subscription.infrastructure.JdbcSubscriptionTransactionRunner
import java.sql.ResultSet
import java.sql.Timestamp
import java.sql.Types
import java.util.UUID

class PostgresSubscriptionRepository(
    private val tx: JdbcSubscriptionTransactionRunner,
) : SubscriptionRepository {

    override fun save(subscription: Subscription) {
        tx.connection().prepareStatement(
            """
            INSERT INTO subscriptions (
                id, user_id, plan, status, provider,
                provider_subscription_id, current_period_end
            )
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (user_id) DO UPDATE SET
                plan = EXCLUDED.plan,
                status = EXCLUDED.status,
                provider = EXCLUDED.provider,
                provider_subscription_id = EXCLUDED.provider_subscription_id,
                current_period_end = EXCLUDED.current_period_end,
                updated_at = now()
            """.trimIndent()
        ).use { statement ->
            statement.setObject(1, subscription.id)
            statement.setObject(2, subscription.userId)
            statement.setString(3, subscription.plan.name)
            statement.setString(4, subscription.status.name)
            statement.setString(5, subscription.provider)
            statement.setString(6, subscription.providerSubscriptionId)

            val end = subscription.currentPeriodEnd
            if (end == null) {
                statement.setNull(7, Types.TIMESTAMP_WITH_TIMEZONE)
            } else {
                statement.setTimestamp(7, Timestamp.from(end))
            }

            statement.executeUpdate()
        }
    }

    override fun findByUserId(userId: UUID): Subscription? =
        tx.connection().prepareStatement(
            """
            SELECT id, user_id, plan, status, provider,
                   provider_subscription_id, current_period_end
            FROM subscriptions
            WHERE user_id = ?
            """.trimIndent()
        ).use { statement ->
            statement.setObject(1, userId)

            statement.executeQuery().use { result ->
                if (result.next()) result.toSubscription() else null
            }
        }

    override fun deleteByUserId(userId: UUID) {
        tx.connection().prepareStatement("DELETE FROM subscriptions WHERE user_id = ?").use { st ->
            st.setObject(1, userId)
            st.executeUpdate()
        }
    }

    private fun ResultSet.toSubscription() = Subscription(
        id = getObject("id", UUID::class.java),
        userId = getObject("user_id", UUID::class.java),
        plan = Plan.valueOf(getString("plan")),
        status = SubscriptionStatus.valueOf(getString("status")),
        provider = getString("provider"),
        providerSubscriptionId = getString("provider_subscription_id"),
        currentPeriodEnd = getTimestamp("current_period_end")?.toInstant(),
    )
}
