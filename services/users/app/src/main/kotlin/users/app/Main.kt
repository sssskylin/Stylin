package users.app

import common.config.DbConfig
import common.config.Env
import common.config.migrate
import common.grpc.runGrpcServer
import common.kafka.KafkaClients
import common.outbox.JdbcOutbox
import common.outbox.OutboxPublisher
import io.grpc.ServerBuilder
import io.grpc.protobuf.services.HealthStatusManager
import kotlinx.coroutines.Dispatchers
import users.application.contracts.mapping.UserMapper
import users.application.services.DefaultUserService
import users.application.services.DefaultUserValidator
import users.infrastructure.JdbcTransactionRunner
import users.infrastructure.OutboxUserEvents
import users.infrastructure.PostgresUserLogRepository
import users.infrastructure.PostgresUserRepository
import users.infrastructure.security.BcryptPasswordHasher
import users.infrastructure.security.JwtConfig
import users.infrastructure.security.JwtTokenIssuer
import users.presentation.UsersGrpcService
import java.time.Clock
import java.time.Duration

fun main() {
    val dbConfig = DbConfig.fromEnv()
    val secret = Env.required("JWT_SECRET")
    require(secret.toByteArray().size >= 32) { "JWT_SECRET must be at least 32 bytes long" }
    val jwt = JwtConfig(
        secret = secret,
        issuer = Env.optional("JWT_ISSUER") ?: "closet",
        audience = Env.optional("JWT_AUDIENCE") ?: "closet-clients",
        ttl = Duration.ofMinutes(Env.long("JWT_TTL_MINUTES", 60)),
    )

    val dataSource = dbConfig.dataSource("users-pool")
    dataSource.migrate()

    val clock = Clock.systemUTC()
    val dbDispatcher = Dispatchers.IO.limitedParallelism(dbConfig.poolSize)
    val tx = JdbcTransactionRunner(dataSource)

    val producer = KafkaClients.producer(Env.required("KAFKA_BOOTSTRAP_SERVERS"))
    val outbox = OutboxPublisher(dataSource, producer)

    val userService = DefaultUserService(
        users = PostgresUserRepository(tx),
        logs = PostgresUserLogRepository(tx),
        hasher = BcryptPasswordHasher(),
        tokens = JwtTokenIssuer(jwt, clock),
        tx = tx,
        clock = clock,
        validator = DefaultUserValidator(),
        mapper = UserMapper(),
        events = OutboxUserEvents(JdbcOutbox(tx::connection), clock),
    )

    val health = HealthStatusManager()
    val server = ServerBuilder.forPort(Env.int("GRPC_PORT", 9091))
        .addService(UsersGrpcService(userService, dbDispatcher))
        .addService(health.healthService)
        .build()

    runGrpcServer(
        name = "users-service",
        server = server,
        health = health,
        grace = Duration.ofSeconds(Env.long("SHUTDOWN_GRACE_SECONDS", 25)),
        start = outbox::start,
        // Order: finish the outbox relay, then close the producer, then the pool.
        shutdownSteps = listOf(
            "outbox" to outbox::close,
            "kafka producer" to { producer.close(Duration.ofSeconds(10)) },
            "db pool" to dataSource::close,
        ),
    )
}
