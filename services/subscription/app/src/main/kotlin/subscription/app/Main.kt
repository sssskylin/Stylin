package subscription.app

import common.config.DbConfig
import common.config.Env
import common.config.migrate
import common.events.Topics
import common.events.UserDeleted
import common.grpc.runGrpcServer
import common.kafka.KafkaClients
import common.kafka.KafkaEventConsumer
import io.grpc.ServerBuilder
import io.grpc.protobuf.services.HealthStatusManager
import kotlinx.coroutines.Dispatchers
import subscription.application.contracts.mapping.SubscriptionMapper
import subscription.application.services.DefaultSubscriptionService
import subscription.infrastructure.JdbcSubscriptionTransactionRunner
import subscription.infrastructure.PostgresSubscriptionRepository
import subscription.presentation.SubscriptionGrpcService
import java.time.Clock
import java.time.Duration
import java.util.UUID

fun main() {
    val dbConfig = DbConfig.fromEnv()
    val dataSource = dbConfig.dataSource("subscription-pool")
    dataSource.migrate()

    val dbDispatcher = Dispatchers.IO.limitedParallelism(dbConfig.poolSize)
    val tx = JdbcSubscriptionTransactionRunner(dataSource)
    val service = DefaultSubscriptionService(
        subscriptions = PostgresSubscriptionRepository(tx),
        tx = tx,
        clock = Clock.systemUTC(),
        mapper = SubscriptionMapper(),
    )

    val kafka = Env.required("KAFKA_BOOTSTRAP_SERVERS")
    val dltProducer = KafkaClients.producer(kafka)
    // Deleting by user id is naturally idempotent, so redelivery of UserDeleted is harmless.
    val userDeleted = KafkaEventConsumer(Topics.USER_DELETED, "subscription", kafka, dltProducer) { _, payload ->
        service.purgeUser(UUID.fromString(UserDeleted.decode(payload).userId))
    }

    val health = HealthStatusManager()
    val server = ServerBuilder.forPort(Env.int("GRPC_PORT", 9092))
        .addService(SubscriptionGrpcService(service, service, dbDispatcher))
        .addService(health.healthService)
        .build()

    runGrpcServer(
        name = "subscription-service",
        server = server,
        health = health,
        grace = Duration.ofSeconds(Env.long("SHUTDOWN_GRACE_SECONDS", 25)),
        start = userDeleted::start,
        shutdownSteps = listOf(
            "kafka consumer" to userDeleted::close,
            "kafka producer" to { dltProducer.close(Duration.ofSeconds(10)) },
            "db pool" to dataSource::close,
        ),
    )
}
