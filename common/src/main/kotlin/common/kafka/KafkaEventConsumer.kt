package common.kafka

import io.github.oshai.kotlinlogging.KotlinLogging
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.serialization.StringDeserializer
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * At-least-once consumer on its own thread (KafkaConsumer is not thread-safe).
 * Offsets are committed after each polled batch is handled; a message that keeps failing is retried [maxAttempts]
 * times with backoff and then parked in `<topic>.dlt` so it cannot block the partition. [handler] must be idempotent.
 * [close] finishes the current batch, commits offsets and then stops.
 */
class KafkaEventConsumer(
    private val topic: String,
    private val groupId: String,
    private val bootstrapServers: String,
    private val dltProducer: Producer<String, String>,
    private val maxAttempts: Int = 5,
    private val handler: (key: String?, payload: String) -> Unit,
) : AutoCloseable {

    private val log = KotlinLogging.logger {}
    private val running = AtomicBoolean(true)
    private val thread = Thread(::run, "kafka-$groupId-$topic")

    fun start() = thread.start()

    private fun run() {
        while (running.get()) {
            try {
                consumeLoop()
            } catch (e: Exception) {
                log.error(e) { "Consumer $groupId/$topic crashed, restarting in 5s" }
                sleepWhileRunning(5_000)
            }
        }
    }

    private fun consumeLoop() {
        val props = mapOf(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG to bootstrapServers,
            ConsumerConfig.GROUP_ID_CONFIG to groupId,
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG to StringDeserializer::class.java.name,
            ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG to false,
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG to "earliest",
            ConsumerConfig.MAX_POLL_RECORDS_CONFIG to 50,
        )
        KafkaConsumer<String, String>(props).use { consumer ->
            consumer.subscribe(listOf(topic))
            while (running.get()) {
                val records = consumer.poll(Duration.ofSeconds(1))
                if (records.isEmpty) continue
                records.forEach(::handleWithRetry)
                consumer.commitSync()
            }
        }
    }

    private fun handleWithRetry(record: ConsumerRecord<String, String>) {
        var pause = 200L
        for (attempt in 1..maxAttempts) {
            try {
                handler(record.key(), record.value())
                return
            } catch (e: Exception) {
                log.warn(e) { "Handling ${record.topic()}@${record.offset()} failed (attempt $attempt/$maxAttempts)" }
                if (attempt < maxAttempts) {
                    sleepWhileRunning(pause)
                    pause = (pause * 2).coerceAtMost(5_000)
                }
            }
        }
        log.error { "Giving up on ${record.topic()}@${record.offset()}, moving to $topic.dlt" }
        dltProducer.send(ProducerRecord("$topic.dlt", record.key(), record.value())).get(10, TimeUnit.SECONDS)
    }

    private fun sleepWhileRunning(millis: Long) {
        val until = System.currentTimeMillis() + millis
        while (running.get() && System.currentTimeMillis() < until) Thread.sleep(50)
    }

    override fun close() {
        running.set(false)
        thread.join(15_000)
    }
}
