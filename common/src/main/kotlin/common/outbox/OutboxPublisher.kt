package common.outbox

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import java.time.Duration
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

/**
 * Transactional outbox relay: reads unpublished rows and publishes them to Kafka (at-least-once).
 * Several instances can run side by side thanks to FOR UPDATE SKIP LOCKED. Consumers must be idempotent.
 */
class OutboxPublisher(
    private val dataSource: DataSource,
    private val producer: Producer<String, String>,
    private val pollInterval: Duration = Duration.ofMillis(500),
    private val batchSize: Int = 100,
) : AutoCloseable {

    private val log = KotlinLogging.logger {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1) + CoroutineName("outbox"))
    private var job: Job? = null

    fun start() {
        job = scope.launch {
            while (isActive) {
                val sent = try {
                    publishBatch()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.warn(e) { "Outbox publish failed, will retry" }
                    0
                }
                if (sent == 0) delay(pollInterval.toMillis())
            }
        }
    }

    private fun publishBatch(): Int =
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val rows = connection.prepareStatement(
                    """
                    SELECT id, topic, event_key, payload FROM outbox
                    WHERE published_at IS NULL ORDER BY id LIMIT ? FOR UPDATE SKIP LOCKED
                    """.trimIndent(),
                ).use { st ->
                    st.setInt(1, batchSize)
                    st.executeQuery().use { rs ->
                        buildList { while (rs.next()) add(Row(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4))) }
                    }
                }
                if (rows.isEmpty()) {
                    connection.rollback()
                    return 0
                }
                rows.map { producer.send(ProducerRecord(it.topic, it.key, it.payload)) }
                    .forEach { it.get(10, TimeUnit.SECONDS) }
                connection.prepareStatement("UPDATE outbox SET published_at = now() WHERE id = ANY(?)").use { st ->
                    st.setArray(1, connection.createArrayOf("bigint", rows.map { it.id }.toTypedArray()))
                    st.executeUpdate()
                }
                connection.commit()
                rows.size
            } catch (e: Throwable) {
                runCatching { connection.rollback() }
                throw e
            }
        }

    /** Stops the relay. The Kafka producer is owned (and closed) by the caller, after this. */
    override fun close() {
        runBlocking { job?.cancelAndJoin() }
        scope.cancel()
    }

    private data class Row(val id: Long, val topic: String, val key: String, val payload: String)
}
