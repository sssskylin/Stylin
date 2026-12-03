package collage.application.services

import collage.application.contracts.CollageValidator
import collage.application.contracts.dto.CollageDto
import collage.application.contracts.mapping.CollageMapper
import collage.application.contracts.requests.CreateCollageRequest
import collage.application.contracts.requests.LayerRequest
import collage.domain.Collage
import collage.domain.CollageStatus
import collage.domain.exceptions.CollageNotFoundException
import common.errors.DependencyUnavailableException
import collage.domain.exceptions.ItemsNotAvailableException
import collage.domain.exceptions.PlanLimitExceededException
import collage.infrastructure.abstractions.CollageRepository
import collage.infrastructure.abstractions.ImageStorage
import collage.infrastructure.abstractions.ItemImage
import collage.infrastructure.abstractions.RenderQueue
import collage.infrastructure.abstractions.SubscriptionClient
import collage.infrastructure.abstractions.TransactionRunner
import collage.infrastructure.abstractions.WardrobeClient
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class DefaultCollageServiceTest {

    private lateinit var collages: CollageRepository
    private lateinit var wardrobe: WardrobeClient
    private lateinit var subscription: SubscriptionClient
    private lateinit var storage: ImageStorage
    private lateinit var tx: TransactionRunner
    private lateinit var mapper: CollageMapper
    private lateinit var queue: RenderQueue
    private lateinit var service: DefaultCollageService

    private val userId = UUID.fromString("00000000-0000-0000-0000-0000000000aa")
    private val itemId = UUID.fromString("00000000-0000-0000-0000-0000000000cc")
    private val collageId = UUID.fromString("00000000-0000-0000-0000-0000000000dd")
    private val dto = mockk<CollageDto>()

    private val request = CreateCollageRequest(
        userId = userId,
        title = "  Summer  ",
        canvasWidth = 800,
        canvasHeight = 600,
        layers = listOf(LayerRequest(itemId.toString(), 10.0, 20.0)),
    )

    @BeforeEach
    fun setUp() {
        collages = mockk(relaxed = true)
        wardrobe = mockk()
        subscription = mockk()
        storage = mockk(relaxed = true)
        tx = mockk()
        mapper = mockk()
        queue = mockk(relaxed = true)

        every { tx.inTransaction<Any?>(any()) } answers { firstArg<() -> Any?>().invoke() }
        every { mapper.toDto(any<Collage>()) } returns dto
        coEvery { wardrobe.getItems(userId, any()) } returns listOf(ItemImage(itemId, "Shirt", "http://img"))
        coEvery { subscription.maxOutfits(userId) } returns 5
        every { collages.countByUser(userId) } returns 0

        service = DefaultCollageService(
            collages = collages,
            wardrobe = wardrobe,
            subscription = subscription,
            storage = storage,
            tx = tx,
            validator = DefaultCollageValidator(),
            mapper = mapper,
            renderQueue = queue,
            dbDispatcher = Dispatchers.Unconfined,
            clock = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC),
            ids = { collageId },
        )
    }

    @Test
    fun `create stores collage as RENDERING and enqueues render`() = runTest {
        val saved = slot<Collage>()
        every { collages.insert(capture(saved)) } just Runs

        val result = service.create(request)

        assertThat(result).isSameAs(dto)
        assertThat(saved.captured.status).isEqualTo(CollageStatus.RENDERING)
        assertThat(saved.captured.title).isEqualTo("Summer")
        verify(exactly = 1) { queue.submit(collageId) }
    }

    @Test
    fun `create fails when an item is not in the wardrobe and creates nothing`() = runTest {
        coEvery { wardrobe.getItems(userId, any()) } returns emptyList()

        val failure = runCatching { service.create(request) }.exceptionOrNull()

        assertThat(failure).isInstanceOf(ItemsNotAvailableException::class.java)
        verify(exactly = 0) { collages.insert(any()) }
        verify(exactly = 0) { queue.submit(any()) }
    }

    @Test
    fun `create fails when plan limit is reached`() = runTest {
        every { collages.countByUser(userId) } returns 5

        val failure = runCatching { service.create(request) }.exceptionOrNull()

        assertThat(failure).isInstanceOf(PlanLimitExceededException::class.java)
        verify(exactly = 0) { collages.insert(any()) }
    }

    @Test
    fun `create falls back to FREE limit when subscription is unavailable`() = runTest {
        coEvery { subscription.maxOutfits(userId) } throws DependencyUnavailableException("subscription")
        every { collages.countByUser(userId) } returns 4

        val result = service.create(request)

        assertThat(result).isSameAs(dto)
        verify(exactly = 1) { collages.insert(any()) }
    }

    @Test
    fun `create does not degrade when subscription is down and FREE limit is already used`() = runTest {
        coEvery { subscription.maxOutfits(userId) } throws DependencyUnavailableException("subscription")
        every { collages.countByUser(userId) } returns 5

        val failure = runCatching { service.create(request) }.exceptionOrNull()

        assertThat(failure).isInstanceOf(PlanLimitExceededException::class.java)
    }

    @Test
    fun `create propagates wardrobe outage and creates nothing`() = runTest {
        coEvery { wardrobe.getItems(userId, any()) } throws DependencyUnavailableException("wardrobe")

        val failure = runCatching { service.create(request) }.exceptionOrNull()

        assertThat(failure).isInstanceOf(DependencyUnavailableException::class.java)
        verify(exactly = 0) { collages.insert(any()) }
    }

    @Test
    fun `create rejects invalid input before calling other services`() = runTest {
        val failure = runCatching { service.create(request.copy(layers = emptyList())) }.exceptionOrNull()

        assertThat(failure).isInstanceOf(collage.domain.exceptions.InvalidCollageDataException::class.java)
        verify(exactly = 0) { collages.lockUser(any()) }
    }

    @Test
    fun `get throws CollageNotFound for unknown collage`() = runTest {
        every { collages.findById(collageId, userId) } returns null

        val failure = runCatching { service.get(userId, collageId) }.exceptionOrNull()

        assertThat(failure).isInstanceOf(CollageNotFoundException::class.java)
    }

    @Test
    fun `delete removes collage and its image`() = runTest {
        val existing = Collage(
            collageId, userId, "t", 800, 600, CollageStatus.READY, "key.png", null, emptyList(), Instant.EPOCH,
        )
        every { collages.findById(collageId, userId) } returns existing
        every { collages.delete(collageId, userId) } returns true

        service.delete(userId, collageId)

        verify { collages.delete(collageId, userId) }
        verify { storage.delete("key.png") }
    }
}
