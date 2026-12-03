package collage.application.services

import collage.domain.Collage
import collage.domain.CollageStatus
import common.errors.DependencyUnavailableException
import collage.domain.exceptions.ItemsNotAvailableException
import collage.infrastructure.abstractions.CollageRenderer
import collage.infrastructure.abstractions.CollageRepository
import collage.infrastructure.abstractions.ImageStorage
import collage.infrastructure.abstractions.RenderQueue
import collage.infrastructure.abstractions.TransactionRunner
import collage.infrastructure.abstractions.WardrobeClient
import common.resilience.retrying
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Clock
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class RenderWorker(
    private val collages: CollageRepository,
    private val wardrobe: WardrobeClient,
    private val renderer: CollageRenderer,
    private val storage: ImageStorage,
    private val tx: TransactionRunner,
    private val dbDispatcher: CoroutineDispatcher,
    private val clock: Clock,
    private val workers: Int = 4,
    private val renderTimeout: Duration = Duration.ofSeconds(60),
    private val sweepInterval: Duration = Duration.ofSeconds(30),
    private val shutdownTimeout: Duration = Duration.ofSeconds(20),
    private val ids: () -> UUID = UUID::randomUUID,
) : RenderQueue, AutoCloseable {

    private val log = KotlinLogging.logger {}
    private val queue = Channel<UUID>(QUEUE_CAPACITY)
    private val inFlight: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineName("collage-render"))
    private val consumers = mutableListOf<Job>()
    private var sweeper: Job? = null

    private companion object {
        const val QUEUE_CAPACITY = 256
        const val SWEEP_BATCH = 100
    }

    fun start() {
        repeat(workers) { n ->
            consumers += scope.launch(CoroutineName("render-worker-$n")) {
                for (id in queue) process(id)
            }
        }
        sweeper = scope.launch(CoroutineName("render-sweeper")) {
            while (isActive) {
                try {
                    requeueStuck()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log.warn(e) { "Sweep failed" }
                }
                delay(sweepInterval.toMillis())
            }
        }
    }

    override fun submit(collageId: UUID) {
        if (queue.trySend(collageId).isFailure) {
            log.warn { "Render queue is full or closed, collage $collageId will be picked up by the sweeper" }
        }
    }

    private suspend fun requeueStuck() {
        val cutoff = clock.instant().minus(renderTimeout.multipliedBy(2))
        val stuck = db { collages.findIdsByStatusBefore(CollageStatus.RENDERING, cutoff, SWEEP_BATCH) }
        stuck.forEach(::submit)
    }

    private suspend fun process(id: UUID) {
        if (!inFlight.add(id)) return
        try {
            val collage = db { collages.findAnyById(id) } ?: return
            if (collage.status != CollageStatus.RENDERING) return
            renderAndStore(collage)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error(e) { "Unexpected error while rendering collage $id" }
        } finally {
            inFlight.remove(id)
        }
    }

    private suspend fun renderAndStore(collage: Collage) {
        val key = "users/${collage.userId}/collages/${collage.id}/${ids()}.png"
        var uploaded = false
        try {
            val png = withTimeout(renderTimeout.toMillis()) { renderOnce(collage) }
            withContext(Dispatchers.IO) { storage.put(key, "image/png", png) }
            uploaded = true

            val saved = db { collages.update(collage.markReady(key)) }
            if (!saved) {
                deleteQuietly(key)
            }
        } catch (e: TimeoutCancellationException) {
            fail(collage, "Rendering timed out", key.takeIf { uploaded })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.warn(e) { "Rendering of collage ${collage.id} failed" }
            fail(collage, e.message ?: "Rendering failed", key.takeIf { uploaded })
        }
    }

    private suspend fun renderOnce(collage: Collage): ByteArray {
        val itemIds = collage.layers.mapTo(linkedSetOf()) { it.itemId }
        val items = retrying(
            attempts = 3,
            initialDelay = Duration.ofSeconds(1),
            retryOn = { it is DependencyUnavailableException },
        ) { wardrobe.getItems(collage.userId, itemIds) }

        val missing = itemIds - items.map { it.id }.toSet()
        if (missing.isNotEmpty()) throw ItemsNotAvailableException(missing)
        return renderer.render(collage, items)
    }

    private suspend fun fail(collage: Collage, reason: String, orphanKey: String?) {
        orphanKey?.let { deleteQuietly(it) }
        db { collages.update(collage.markFailed(reason)) }
    }

    private suspend fun deleteQuietly(key: String) = withContext(Dispatchers.IO) {
        runCatching { storage.delete(key) }
            .onFailure { log.warn(it) { "Failed to delete $key, orphaned object left" } }
    }

    private suspend fun <T> db(block: () -> T): T = withContext(dbDispatcher) { tx.inTransaction(block) }

    override fun close() {
        queue.close()
        sweeper?.cancel()
        val finished = runBlocking { withTimeoutOrNull(shutdownTimeout.toMillis()) { consumers.joinAll() } }
        if (finished == null) log.warn { "Render workers did not finish in $shutdownTimeout, cancelling" }
        scope.cancel()
    }
}
