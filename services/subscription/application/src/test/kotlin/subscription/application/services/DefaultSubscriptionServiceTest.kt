package subscription.application.services

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import subscription.application.contracts.mapping.SubscriptionMapper
import subscription.application.contracts.requests.ProviderEventRequest
import subscription.domain.Plan
import subscription.domain.Subscription
import subscription.domain.SubscriptionStatus
import subscription.domain.exceptions.InvalidSubscriptionDataException
import subscription.domain.exceptions.PlanLimitExceededException
import subscription.infrastructure.abstractions.SubscriptionRepository
import subscription.infrastructure.abstractions.TransactionRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class DefaultSubscriptionServiceTest {

    private lateinit var repo: SubscriptionRepository
    private lateinit var service: DefaultSubscriptionService

    private val userId = UUID.fromString("00000000-0000-0000-0000-0000000000aa")
    private val now = Instant.parse("2026-06-01T00:00:00Z")

    @BeforeEach
    fun setUp() {
        repo = mockk()
        val tx = mockk<TransactionRunner>()
        every { tx.inTransaction<Any?>(any()) } answers { firstArg<() -> Any?>().invoke() }
        service = DefaultSubscriptionService(
            subscriptions = repo,
            tx = tx,
            clock = Clock.fixed(now, ZoneOffset.UTC),
            mapper = SubscriptionMapper(),
            ids = { UUID.fromString("00000000-0000-0000-0000-0000000000bb") },
        )
    }

    private fun premium(end: Instant, status: SubscriptionStatus = SubscriptionStatus.ACTIVE) =
        Subscription(UUID.randomUUID(), userId, Plan.PREMIUM, status, "stripe", "sub_1", end)

    @Test
    fun `user without subscription gets FREE plan with limits`() {
        every { repo.findByUserId(userId) } returns null

        val dto = service.getSubscription(userId)

        assertThat(dto.plan).isEqualTo("FREE")
        assertThat(dto.entitled).isFalse()
        assertThat(dto.limits.maxItems).isEqualTo(30)
        assertThat(dto.limits.maxOutfits).isEqualTo(5)
    }

    @Test
    fun `entitled premium user has unlimited limits`() {
        every { repo.findByUserId(userId) } returns premium(now.plusSeconds(3600))

        val limits = service.limitsOf(userId)

        assertThat(limits.maxItems).isEqualTo(Int.MAX_VALUE)
    }

    @Test
    fun `premium with expired period falls back to FREE`() {
        every { repo.findByUserId(userId) } returns premium(now.minusSeconds(1))

        assertThat(service.planOf(userId)).isEqualTo(Plan.FREE)
    }

    @Test
    fun `requireItemSlot throws when FREE limit reached`() {
        every { repo.findByUserId(userId) } returns null

        assertThrows(PlanLimitExceededException::class.java) { service.requireItemSlot(userId, 30) }
        service.requireItemSlot(userId, 29)
    }

    @Test
    fun `applyProviderEvent saves normalized subscription and reuses existing id`() {
        val existing = premium(now)
        val saved = slot<Subscription>()
        every { repo.findByUserId(userId) } returns existing
        every { repo.save(capture(saved)) } just Runs

        service.applyProviderEvent(
            ProviderEventRequest(userId, " premium ", "active", " stripe ", " sub_2 ", "2026-07-01T00:00:00Z"),
        )

        assertThat(saved.captured.id).isEqualTo(existing.id)
        assertThat(saved.captured.plan).isEqualTo(Plan.PREMIUM)
        assertThat(saved.captured.provider).isEqualTo("stripe")
        assertThat(saved.captured.providerSubscriptionId).isEqualTo("sub_2")
    }

    @Test
    fun `applyProviderEvent rejects unknown plan and bad date without touching the db`() {
        assertThrows(InvalidSubscriptionDataException::class.java) {
            service.applyProviderEvent(ProviderEventRequest(userId, "GOLD", "ACTIVE", "stripe", null, null))
        }
        assertThrows(InvalidSubscriptionDataException::class.java) {
            service.applyProviderEvent(ProviderEventRequest(userId, "PREMIUM", "ACTIVE", "stripe", null, "tomorrow"))
        }
        verify(exactly = 0) { repo.save(any()) }
    }

    @Test
    fun `purgeUser deletes the subscription and is safe to repeat`() {
        every { repo.deleteByUserId(userId) } just Runs

        service.purgeUser(userId)
        service.purgeUser(userId)

        verify(exactly = 2) { repo.deleteByUserId(userId) }
    }
}
