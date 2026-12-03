package collage.app

import collage.application.contracts.mapping.CollageMapper
import collage.application.services.DefaultCollageService
import collage.application.services.DefaultCollageValidator
import collage.application.services.RenderWorker
import collage.infrastructure.JdbcCollageTransactionRunner
import collage.infrastructure.grpc.GrpcSubscriptionClient
import collage.infrastructure.grpc.GrpcWardrobeClient
import collage.infrastructure.postgres.PostgresCollageRepository
import collage.infrastructure.render.Java2dCollageRenderer
import collage.infrastructure.render.StorageImageLoader
import collage.infrastructure.s3.S3Config
import collage.infrastructure.s3.S3ImageStorage
import collage.presentation.CollageGrpcService
import common.config.DbConfig
import common.config.Env
import common.config.migrate
import common.events.Topics
import common.events.UserDeleted
import common.grpc.runGrpcServer
import common.kafka.KafkaClients
import common.kafka.KafkaEventConsumer
import io.grpc.ManagedChannelBuilder
import io.grpc.ServerBuilder
import io.grpc.protobuf.services.HealthStatusManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import stylin.proto.subscription.SubscriptionServiceGrpcKt
import stylin.proto.wardrobe.WardrobeServiceGrpcKt
import java.time.Clock
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit

fun main() {
    val dbConfig = DbConfig.fromEnv()
    val dataSource = dbConfig.dataSource("collage-pool")
    dataSource.migrate()

    val clock = Clock.systemUTC()
    // Blocking JDBC work never uses more threads than there are pooled connections.
    val dbDispatcher = Dispatchers.IO.limitedParallelism(dbConfig.poolSize)

    val storage = S3ImageStorage(
        S3Config(
            bucket = Env.required("S3_BUCKET"),
            region = Env.optional("S3_REGION") ?: "us-east-1",
            endpoint = Env.optional("S3_ENDPOINT"),
            publicEndpoint = Env.optional("S3_PUBLIC_ENDPOINT"),
            accessKey = Env.optional("S3_ACCESS_KEY"),
            secretKey = Env.optional("S3_SECRET_KEY"),
            pathStyle = Env.optional("S3_PATH_STYLE")?.toBoolean() ?: false,
            urlTtl = Duration.ofSeconds(Env.long("S3_URL_TTL_SECONDS", 3600)),
            createBucket = Env.optional("S3_CREATE_BUCKET")?.toBoolean() ?: false,
        ),
    )

    val wardrobeChannel = ManagedChannelBuilder.forTarget(Env.required("WARDROBE_GRPC_TARGET")).usePlaintext().build()
    val subscriptionChannel = ManagedChannelBuilder.forTarget(Env.required("SUBSCRIPTION_GRPC_TARGET")).usePlaintext().build()
    val wardrobe = GrpcWardrobeClient(WardrobeServiceGrpcKt.WardrobeServiceCoroutineStub(wardrobeChannel))
    val subscription = GrpcSubscriptionClient(SubscriptionServiceGrpcKt.SubscriptionServiceCoroutineStub(subscriptionChannel))

    val tx = JdbcCollageTransactionRunner(dataSource)
    val repository = PostgresCollageRepository(tx)

    val worker = RenderWorker(
        collages = repository,
        wardrobe = wardrobe,
        renderer = Java2dCollageRenderer(StorageImageLoader(storage, Env.int("MAX_ITEM_IMAGE_BYTES", 10 * 1024 * 1024))),
        storage = storage,
        tx = tx,
        dbDispatcher = dbDispatcher,
        clock = clock,
        workers = Env.int("RENDER_WORKERS", 4),
        renderTimeout = Duration.ofSeconds(Env.long("RENDER_TIMEOUT_SECONDS", 60)),
    )

    val service = DefaultCollageService(
        collages = repository,
        wardrobe = wardrobe,
        subscription = subscription,
        storage = storage,
        tx = tx,
        validator = DefaultCollageValidator(),
        mapper = CollageMapper(storage),
        renderQueue = worker,
        dbDispatcher = dbDispatcher,
        clock = clock,
    )

    val kafka = Env.required("KAFKA_BOOTSTRAP_SERVERS")
    val dltProducer = KafkaClients.producer(kafka)
    val userDeleted = KafkaEventConsumer(Topics.USER_DELETED, "collage", kafka, dltProducer) { _, payload ->
        runBlocking { service.purgeUser(UUID.fromString(UserDeleted.decode(payload).userId)) }
    }

    val health = HealthStatusManager()
    val server = ServerBuilder.forPort(Env.int("GRPC_PORT", 9094))
        .addService(CollageGrpcService(service))
        .addService(health.healthService)
        .build()

    runGrpcServer(
        name = "collage-service",
        server = server,
        health = health,
        grace = Duration.ofSeconds(Env.long("SHUTDOWN_GRACE_SECONDS", 25)),
        start = {
            if (Env.optional("S3_CREATE_BUCKET")?.toBoolean() == true) storage.ensureBucketExists()
            worker.start()
            userDeleted.start()
        },
        // Order: stop intake (done by the runner) -> consumer -> running renders -> clients -> pools.
        shutdownSteps = listOf(
            "kafka consumer" to userDeleted::close,
            "render workers" to worker::close,
            "kafka producer" to { dltProducer.close(Duration.ofSeconds(10)) },
            "channels" to {
                listOf(wardrobeChannel, subscriptionChannel).forEach {
                    it.shutdown()
                    it.awaitTermination(5, TimeUnit.SECONDS)
                }
            },
            "s3" to storage::close,
            "db pool" to dataSource::close,
        ),
    )
}
