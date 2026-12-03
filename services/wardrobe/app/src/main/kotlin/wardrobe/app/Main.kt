package wardrobe.app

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
import stylin.proto.subscription.SubscriptionServiceGrpc
import wardrobe.application.contracts.mapping.WardrobeMapper
import wardrobe.application.services.DefaultBoardService
import wardrobe.application.services.DefaultItemService
import wardrobe.application.services.DefaultWardrobeValidator
import wardrobe.application.services.ImageSpecifier
import wardrobe.infrastructure.JdbcWardrobeTransactionRunner
import wardrobe.infrastructure.grpc.GrpcItemQuota
import wardrobe.infrastructure.postgres.PostgresBoardRepository
import wardrobe.infrastructure.postgres.PostgresItemRepository
import wardrobe.infrastructure.s3.S3ImageStorage
import wardrobe.presentation.WardrobeGrpcService
import java.time.Duration
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val MAX_MESSAGE_BYTES = 16 * 1024 * 1024

fun main() {
    val dbConfig = DbConfig.fromEnv()
    val s3Config = s3ConfigFromEnv()
    val maxPhotoBytes = Env.int("MAX_PHOTO_BYTES", 10 * 1024 * 1024)

    val dataSource = dbConfig.dataSource("wardrobe-pool")
    dataSource.migrate()
    val dbDispatcher = Dispatchers.IO.limitedParallelism(dbConfig.poolSize)

    val storage = S3ImageStorage(s3Config)
    if (s3Config.createBucket) storage.ensureBucketExists()

    val subscriptionChannel = ManagedChannelBuilder.forTarget(Env.required("SUBSCRIPTION_GRPC_TARGET")).usePlaintext().build()

    val tx = JdbcWardrobeTransactionRunner(dataSource)
    val validator = DefaultWardrobeValidator()
    val boardRepository = PostgresBoardRepository(tx)
    val itemRepository = PostgresItemRepository(tx)
    val mapper = WardrobeMapper(storage)

    val items = DefaultItemService(
        items = itemRepository,
        boards = boardRepository,
        storage = storage,
        tx = tx,
        validator = validator,
        specifier = ImageSpecifier(maxPhotoBytes),
        mapper = mapper,
        quota = GrpcItemQuota(SubscriptionServiceGrpc.newBlockingStub(subscriptionChannel)),
    )
    val boards = DefaultBoardService(boardRepository, itemRepository, storage, tx, validator, mapper)

    val kafka = Env.required("KAFKA_BOOTSTRAP_SERVERS")
    val dltProducer = KafkaClients.producer(kafka)
    val userDeleted = KafkaEventConsumer(Topics.USER_DELETED, "wardrobe", kafka, dltProducer) { _, payload ->
        boards.purgeUser(UUID.fromString(UserDeleted.decode(payload).userId))
    }

    val health = HealthStatusManager()
    val server = ServerBuilder.forPort(Env.int("GRPC_PORT", 9093))
        .maxInboundMessageSize(MAX_MESSAGE_BYTES)
        .addService(WardrobeGrpcService(boards, items, dbDispatcher))
        .addService(health.healthService)
        .build()

    runGrpcServer(
        name = "wardrobe-service",
        server = server,
        health = health,
        grace = Duration.ofSeconds(Env.long("SHUTDOWN_GRACE_SECONDS", 25)),
        start = userDeleted::start,
        shutdownSteps = listOf(
            "kafka consumer" to userDeleted::close,
            "kafka producer" to { dltProducer.close(Duration.ofSeconds(10)) },
            "subscription channel" to {
                subscriptionChannel.shutdown()
                subscriptionChannel.awaitTermination(5, TimeUnit.SECONDS)
            },
            "s3" to storage::close,
            "db pool" to dataSource::close,
        ),
    )
}
