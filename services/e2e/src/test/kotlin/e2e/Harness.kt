package e2e

import collage.application.contracts.mapping.CollageMapper
import collage.application.services.DefaultCollageService
import collage.application.services.DefaultCollageValidator
import collage.application.services.RenderWorker
import collage.infrastructure.grpc.GrpcSubscriptionClient
import collage.infrastructure.grpc.GrpcWardrobeClient
import collage.presentation.CollageGrpcService
import io.grpc.ManagedChannel
import io.grpc.Server
import io.grpc.inprocess.InProcessChannelBuilder
import io.grpc.inprocess.InProcessServerBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import stylin.proto.collage.CollageReply
import stylin.proto.collage.CollageServiceGrpcKt
import stylin.proto.collage.CollageStatus
import stylin.proto.collage.GetCollageRequest
import stylin.proto.subscription.SubscriptionServiceGrpc
import stylin.proto.subscription.SubscriptionServiceGrpcKt
import stylin.proto.wardrobe.WardrobeServiceGrpcKt
import subscription.application.contracts.mapping.SubscriptionMapper
import subscription.application.services.DefaultSubscriptionService
import subscription.presentation.SubscriptionGrpcService
import wardrobe.application.contracts.mapping.WardrobeMapper
import wardrobe.application.contracts.requests.CreateBoardRequest
import wardrobe.application.contracts.requests.CreateItemRequest
import wardrobe.application.services.DefaultBoardService
import wardrobe.application.services.DefaultItemService
import wardrobe.application.services.DefaultWardrobeValidator
import wardrobe.application.services.ImageSpecifier
import wardrobe.domain.ImageUpload
import wardrobe.infrastructure.grpc.GrpcItemQuota
import wardrobe.presentation.WardrobeGrpcService
import java.time.Clock
import java.time.Duration
import java.util.UUID

/**
 * Wires REAL subscription, wardrobe and collage services (application + gRPC layers) and connects them with real gRPC
 * clients over in-process transport. Only databases, S3 and image rendering are replaced by in-memory fakes.
 */
class Harness : AutoCloseable {
    private val clock = Clock.systemUTC()
    private val dbDispatcher = Dispatchers.Unconfined
    private val names = List(3) { "e2e-${UUID.randomUUID()}" }

    // ---- subscription
    val subscriptions = InMemorySubscriptions()
    val subscriptionService = DefaultSubscriptionService(
        subscriptions,
        object : subscription.infrastructure.abstractions.TransactionRunner {
            override fun <T> inTransaction(block: () -> T): T = block()
        },
        clock,
        SubscriptionMapper(),
    )
    val subscriptionServer: Server = InProcessServerBuilder.forName(names[0])
        .addService(SubscriptionGrpcService(subscriptionService, subscriptionService, dbDispatcher)).build().start()
    private val subscriptionChannel: ManagedChannel = InProcessChannelBuilder.forName(names[0]).build()

    // ---- wardrobe
    val boardsRepo = InMemoryBoards()
    val itemsRepo = InMemoryItems(boardsRepo)
    val wardrobeStorage = FakeWardrobeStorage()
    private val wardrobeTx = object : wardrobe.infrastructure.abstractions.TransactionRunner {
        override fun <T> inTransaction(block: () -> T): T = block()
    }
    private val validator = DefaultWardrobeValidator()
    private val wardrobeMapper = WardrobeMapper(wardrobeStorage)
    val items = DefaultItemService(
        itemsRepo, boardsRepo, wardrobeStorage, wardrobeTx, validator, ImageSpecifier(1024 * 1024), wardrobeMapper,
        quota = GrpcItemQuota(SubscriptionServiceGrpc.newBlockingStub(subscriptionChannel)),
    )
    val boards = DefaultBoardService(boardsRepo, itemsRepo, wardrobeStorage, wardrobeTx, validator, wardrobeMapper)
    val wardrobeServer: Server = InProcessServerBuilder.forName(names[1])
        .addService(WardrobeGrpcService(boards, items, dbDispatcher)).build().start()
    private val wardrobeChannel: ManagedChannel = InProcessChannelBuilder.forName(names[1]).build()

    // ---- collage
    val collageRepo = InMemoryCollages()
    val collageStorage = FakeCollageStorage()
    val renderer = FakeRenderer()
    private val collageTx = object : collage.infrastructure.abstractions.TransactionRunner {
        override fun <T> inTransaction(block: () -> T): T = block()
    }
    private val wardrobeClient = GrpcWardrobeClient(WardrobeServiceGrpcKt.WardrobeServiceCoroutineStub(wardrobeChannel))
    private val subscriptionClient = GrpcSubscriptionClient(SubscriptionServiceGrpcKt.SubscriptionServiceCoroutineStub(subscriptionChannel))
    private val worker = RenderWorker(
        collageRepo, wardrobeClient, renderer, collageStorage, collageTx, dbDispatcher, clock,
        workers = 2, renderTimeout = Duration.ofSeconds(10), sweepInterval = Duration.ofHours(1),
        shutdownTimeout = Duration.ofSeconds(2),
    )
    val collageService = DefaultCollageService(
        collageRepo, wardrobeClient, subscriptionClient, collageStorage, collageTx, DefaultCollageValidator(),
        CollageMapper(collageStorage), worker, dbDispatcher, clock,
    )
    private val collageServer: Server = InProcessServerBuilder.forName(names[2])
        .addService(CollageGrpcService(collageService)).build().start()
    private val collageChannel: ManagedChannel = InProcessChannelBuilder.forName(names[2]).build()

    /** what the gateway talks to */
    val collage = CollageServiceGrpcKt.CollageServiceCoroutineStub(collageChannel)

    init {
        worker.start()
    }

    fun createItem(userId: UUID, title: String = "Shirt"): UUID {
        val board = boardsRepo.findAll(userId).firstOrNull()?.id
            ?: UUID.fromString(boards.create(CreateBoardRequest(userId, "Board")).id)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3)
        return UUID.fromString(items.create(CreateItemRequest(userId, board, title, null, ImageUpload(jpeg))).id)
    }

    suspend fun awaitStatus(userId: UUID, collageId: String, status: CollageStatus): CollageReply {
        val request = GetCollageRequest.newBuilder().setUserId(userId.toString()).setCollageId(collageId).build()
        return withTimeout(5_000) {
            var reply = collage.getCollage(request)
            while (reply.status != status) {
                delay(25)
                reply = collage.getCollage(request)
            }
            reply
        }
    }

    override fun close() {
        worker.close()
        listOf(collageChannel, wardrobeChannel, subscriptionChannel).forEach { it.shutdownNow() }
        listOf(collageServer, wardrobeServer, subscriptionServer).forEach { it.shutdownNow() }
    }
}
