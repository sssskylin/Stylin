package collage.application.services

import collage.application.contracts.CollageService
import collage.application.contracts.CollageValidator
import collage.application.contracts.dto.CollageDto
import collage.application.contracts.dto.CollageListDto
import collage.application.contracts.mapping.CollageMapper
import collage.application.contracts.requests.CreateCollageRequest
import collage.domain.Collage
import collage.domain.CollageStatus
import collage.domain.exceptions.CollageNotFoundException
import common.errors.DependencyUnavailableException
import collage.domain.exceptions.ItemsNotAvailableException
import collage.domain.exceptions.PlanLimitExceededException
import collage.infrastructure.abstractions.CollageRepository
import collage.infrastructure.abstractions.ImageStorage
import collage.infrastructure.abstractions.RenderQueue
import collage.infrastructure.abstractions.SubscriptionClient
import collage.infrastructure.abstractions.TransactionRunner
import collage.infrastructure.abstractions.WardrobeClient
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock
import java.util.UUID

class DefaultCollageService(
    private val collages: CollageRepository,
    private val wardrobe: WardrobeClient,
    private val subscription: SubscriptionClient,
    private val storage: ImageStorage,
    private val tx: TransactionRunner,
    private val validator: CollageValidator,
    private val mapper: CollageMapper,
    private val renderQueue: RenderQueue,
    private val dbDispatcher: CoroutineDispatcher,
    private val clock: Clock,
    private val ids: () -> UUID = UUID::randomUUID,
) : CollageService {

    private val log = KotlinLogging.logger {}

    private companion object {
        const val FREE_MAX_OUTFITS = 5
    }

    override suspend fun create(req: CreateCollageRequest): CollageDto {
        val title = validator.title(req.title)
        validator.canvas(req.canvasWidth, req.canvasHeight)
        val layers = validator.layers(req.layers)

        val itemIds = layers.mapTo(linkedSetOf()) { it.itemId }
        val found = wardrobe.getItems(req.userId, itemIds).map { it.id }.toSet()
        val missing = itemIds - found
        if (missing.isNotEmpty()) throw ItemsNotAvailableException(missing)

        val maxOutfits = maxOutfits(req.userId)

        val collage = db {
            collages.lockUser(req.userId)
            if (collages.countByUser(req.userId) >= maxOutfits) {
                throw PlanLimitExceededException("outfits", maxOutfits)
            }
            val created = Collage(
                id = ids(),
                userId = req.userId,
                title = title,
                canvasWidth = req.canvasWidth,
                canvasHeight = req.canvasHeight,
                status = CollageStatus.RENDERING,
                imageKey = null,
                failureReason = null,
                layers = layers,
                createdAt = clock.instant(),
            )
            collages.insert(created)
            created
        }

        renderQueue.submit(collage.id)
        return mapper.toDto(collage)
    }

    override suspend fun get(userId: UUID, collageId: UUID): CollageDto = db {
        val collage = collages.findById(collageId, userId) ?: throw CollageNotFoundException()
        mapper.toDto(collage)
    }

    override suspend fun list(userId: UUID): CollageListDto = db {
        CollageListDto(collages.findAll(userId).map(mapper::toDto))
    }

    override suspend fun delete(userId: UUID, collageId: UUID) {
        val removed = db {
            val collage = collages.findById(collageId, userId) ?: throw CollageNotFoundException()
            collages.delete(collageId, userId)
            collage
        }
        removed.imageKey?.let { key ->
            withContext(Dispatchers.IO) {
                runCatching { storage.delete(key) }
                    .onFailure { log.warn(it) { "Collage image $key was not removed from storage" } }
            }
        }
    }

    override suspend fun purgeUser(userId: UUID) {
        val keys = db {
            val keys = collages.findImageKeysByUser(userId)
            collages.deleteAllByUser(userId)
            keys
        }
        withContext(Dispatchers.IO) {
            runCatching { storage.deleteAll(keys) }
                .onFailure { log.warn(it) { "User $userId purged, but ${keys.size} collage images were not removed" } }
        }
    }

    private suspend fun maxOutfits(userId: UUID): Int =
        try {
            subscription.maxOutfits(userId)
        } catch (e: DependencyUnavailableException) {
            log.warn(e) { "Subscription service unavailable, falling back to FREE limit" }
            FREE_MAX_OUTFITS
        }

    private suspend fun <T> db(block: () -> T): T = withContext(dbDispatcher) { tx.inTransaction(block) }
}
