package e2e

import common.grpc.grpcErrorCode
import common.grpc.grpcStatusCode
import io.grpc.Status
import kotlinx.coroutines.runBlocking
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import stylin.proto.collage.CollageStatus
import stylin.proto.collage.CreateCollageRequest
import stylin.proto.collage.Layer
import stylin.proto.collage.ListCollagesRequest
import subscription.application.contracts.requests.ProviderEventRequest
import wardrobe.application.contracts.requests.CreateItemRequest
import wardrobe.domain.ImageUpload
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

/** Collage creation across collage -> wardrobe -> subscription, plus wardrobe -> subscription for the item quota. */
class CollageFlowE2ETest {

    private lateinit var h: Harness
    private val alice = UUID.fromString("00000000-0000-0000-0000-00000000a11c")
    private val bob = UUID.fromString("00000000-0000-0000-0000-0000000000b0")

    @BeforeEach
    fun setUp() {
        h = Harness()
    }

    @AfterEach
    fun tearDown() = h.close()

    private fun request(userId: UUID, vararg itemIds: UUID) =
        CreateCollageRequest.newBuilder()
            .setUserId(userId.toString()).setTitle("Look").setCanvasWidth(800).setCanvasHeight(600)
            .addAllLayers(itemIds.map { Layer.newBuilder().setItemId(it.toString()).setX(10.0).setY(20.0).setScale(1.0).build() })
            .build()

    private suspend fun failureOf(block: suspend () -> Unit): Throwable =
        runCatching { block() }.exceptionOrNull() ?: error("expected the call to fail")

    private suspend fun collagesOf(userId: UUID) =
        h.collage.listCollages(ListCollagesRequest.newBuilder().setUserId(userId.toString()).build()).collagesList

    @Test
    fun `success - items exist, quota allows, collage ends up READY with an image`() = runBlocking {
        val item = h.createItem(alice)

        val created = h.collage.createCollage(request(alice, item))
        assertThat(created.status).isEqualTo(CollageStatus.COLLAGE_STATUS_RENDERING)

        val ready = h.awaitStatus(alice, created.id, CollageStatus.COLLAGE_STATUS_READY)
        assertThat(ready.hasImageUrl()).isTrue()
        assertThat(h.collageStorage.keys).hasSize(1)
    }

    @Test
    fun `someone else's or unknown item - rejected and nothing is created`() = runBlocking {
        val alicesItem = h.createItem(alice)

        val stolen = failureOf { h.collage.createCollage(request(bob, alicesItem)) }
        val unknown = failureOf { h.collage.createCollage(request(bob, UUID.randomUUID())) }

        assertThat(stolen.grpcStatusCode()).isEqualTo(Status.Code.INVALID_ARGUMENT)
        assertThat(stolen.grpcErrorCode()).isEqualTo("items_not_available")
        assertThat(unknown.grpcErrorCode()).isEqualTo("items_not_available")
        assertThat(collagesOf(bob)).isEmpty()
    }

    @Test
    fun `sixth collage on the FREE plan is rejected, PREMIUM lifts the limit`() = runBlocking {
        val item = h.createItem(alice)
        repeat(5) { h.collage.createCollage(request(alice, item)) }

        val sixth = failureOf { h.collage.createCollage(request(alice, item)) }
        assertThat(sixth.grpcStatusCode()).isEqualTo(Status.Code.RESOURCE_EXHAUSTED)
        assertThat(sixth.grpcErrorCode()).isEqualTo("plan_limit_exceeded")
        assertThat(collagesOf(alice)).hasSize(5)

        h.subscriptionService.applyProviderEvent(
            ProviderEventRequest(alice, "PREMIUM", "ACTIVE", "test", null, Instant.now().plus(30, ChronoUnit.DAYS).toString()),
        )
        h.collage.createCollage(request(alice, item))
        assertThat(collagesOf(alice)).hasSize(6)
    }

    @Test
    fun `subscription down - collage creation degrades to the FREE limit instead of failing`() = runBlocking {
        val item = h.createItem(alice)
        h.subscriptionServer.shutdownNow().awaitTermination()

        val created = h.collage.createCollage(request(alice, item))

        assertThat(created.status).isEqualTo(CollageStatus.COLLAGE_STATUS_RENDERING)
    }

    @Test
    fun `wardrobe down - 503-style UNAVAILABLE and no partial data`() = runBlocking {
        val item = h.createItem(alice)
        h.wardrobeServer.shutdownNow().awaitTermination()

        val failure = failureOf { h.collage.createCollage(request(alice, item)) }

        assertThat(failure.grpcStatusCode()).isEqualTo(Status.Code.UNAVAILABLE)
        assertThat(failure.grpcErrorCode()).isEqualTo("dependency_unavailable")
        assertThat(collagesOf(alice)).isEmpty()
    }

    @Test
    fun `render failure - collage becomes FAILED and nothing is left in storage`() = runBlocking {
        val item = h.createItem(alice)
        h.renderer.fail = true

        val created = h.collage.createCollage(request(alice, item))
        val failed = h.awaitStatus(alice, created.id, CollageStatus.COLLAGE_STATUS_FAILED)

        assertThat(failed.failureReason).contains("boom")
        assertThat(h.collageStorage.keys).isEmpty()
    }

    @Test
    fun `wardrobe item quota is enforced through the subscription service`() = runBlocking {
        repeat(30) { h.createItem(alice, "Item $it") }

        val board = h.boardsRepo.findAll(alice).first().id
        val failure = runCatching {
            h.items.create(CreateItemRequest(alice, board, "One too many", null, ImageUpload(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1))))
        }.exceptionOrNull()

        assertThat(failure).isInstanceOf(wardrobe.domain.exceptions.PlanLimitExceededException::class.java)
        assertThat(h.itemsRepo.countByUser(alice)).isEqualTo(30)
    }

    @Test
    fun `user deletion cleanup removes data in every service and is idempotent on redelivery`() = runBlocking {
        val item = h.createItem(alice)
        val created = h.collage.createCollage(request(alice, item))
        h.awaitStatus(alice, created.id, CollageStatus.COLLAGE_STATUS_READY)
        h.subscriptionService.applyProviderEvent(
            ProviderEventRequest(alice, "PREMIUM", "ACTIVE", "test", null, Instant.now().plus(1, ChronoUnit.DAYS).toString()),
        )

        // what the three UserDeleted consumers do; the second round simulates Kafka redelivery
        repeat(2) {
            h.collageService.purgeUser(alice)
            h.boards.purgeUser(alice)
            h.itemsRepo.cascade()
            h.subscriptionService.purgeUser(alice)
        }

        assertThat(collagesOf(alice)).isEmpty()
        assertThat(h.collageStorage.keys).isEmpty()
        assertThat(h.boardsRepo.findAll(alice)).isEmpty()
        assertThat(h.itemsRepo.countByUser(alice)).isZero()
        assertThat(h.wardrobeStorage.keys).isEmpty()
        assertThat(h.subscriptionService.planOf(alice).name).isEqualTo("FREE")
    }
}
