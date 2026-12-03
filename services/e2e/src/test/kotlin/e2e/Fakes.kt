package e2e

import collage.domain.Collage
import collage.domain.CollageStatus
import collage.domain.exceptions.RenderFailedException
import collage.infrastructure.abstractions.CollageRenderer
import collage.infrastructure.abstractions.CollageRepository
import collage.infrastructure.abstractions.ItemImage
import subscription.domain.Subscription
import subscription.infrastructure.abstractions.SubscriptionRepository
import wardrobe.domain.Board
import wardrobe.domain.Item
import wardrobe.infrastructure.abstractions.BoardRepository
import wardrobe.infrastructure.abstractions.ItemRepository
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class InMemorySubscriptions : SubscriptionRepository {
    private val data = ConcurrentHashMap<UUID, Subscription>()
    override fun save(subscription: Subscription) {
        data[subscription.userId] = subscription
    }
    override fun findByUserId(userId: UUID): Subscription? = data[userId]
    override fun deleteByUserId(userId: UUID) {
        data.remove(userId)
    }
}

class InMemoryBoards : BoardRepository {
    val data = ConcurrentHashMap<UUID, Board>()
    override fun insert(board: Board) {
        data[board.id] = board
    }
    override fun findById(id: UUID, userId: UUID) = data[id]?.takeIf { it.userId == userId }
    override fun findByIdForUpdate(id: UUID, userId: UUID) = findById(id, userId)
    override fun findAll(userId: UUID) = data.values.filter { it.userId == userId }
    override fun rename(id: UUID, userId: UUID, name: String) {
        findById(id, userId)?.let { data[id] = it.copy(title = name) }
    }
    override fun delete(id: UUID, userId: UUID) = findById(id, userId)?.let { data.remove(id) } != null
    override fun deleteAllByUser(userId: UUID) {
        data.values.removeIf { it.userId == userId }
    }
}

class InMemoryItems(private val boards: InMemoryBoards) : ItemRepository {
    val data = ConcurrentHashMap<UUID, Item>()
    override fun insert(item: Item) {
        data[item.id] = item
    }
    override fun findById(id: UUID, boardId: UUID, userId: UUID) =
        data[id]?.takeIf { it.boardId == boardId && it.userId == userId }
    override fun findByIdForUpdate(id: UUID, boardId: UUID, userId: UUID) = findById(id, boardId, userId)
    override fun update(item: Item) {
        data[item.id] = item
    }
    override fun delete(id: UUID, boardId: UUID, userId: UUID) = findById(id, boardId, userId)?.let { data.remove(id) } != null
    override fun findByBoard(boardId: UUID, userId: UUID) = data.values.filter { it.boardId == boardId && it.userId == userId }
    override fun countByBoard(boardId: UUID) = data.values.count { it.boardId == boardId }
    override fun imageKeysByBoard(boardId: UUID, userId: UUID) = findByBoard(boardId, userId).map { it.image.key }
    override fun imageKeysByUser(userId: UUID) = data.values.filter { it.userId == userId }.map { it.image.key }
    override fun findByIds(userId: UUID, ids: Collection<UUID>) = data.values.filter { it.userId == userId && it.id in ids }
    override fun countByUser(userId: UUID) = data.values.count { it.userId == userId }

    /** mimics ON DELETE CASCADE from boards to items */
    fun cascade() {
        data.values.removeIf { it.boardId !in boards.data }
    }
}

class InMemoryCollages : CollageRepository {
    private val data = ConcurrentHashMap<UUID, Collage>()
    override fun insert(collage: Collage) {
        data[collage.id] = collage
    }
    override fun update(collage: Collage): Boolean {
        if (!data.containsKey(collage.id)) return false
        data[collage.id] = collage
        return true
    }
    override fun findById(id: UUID, userId: UUID) = data[id]?.takeIf { it.userId == userId }
    override fun findAnyById(id: UUID) = data[id]
    override fun findAll(userId: UUID) = data.values.filter { it.userId == userId }.sortedByDescending { it.createdAt }
    override fun countByUser(userId: UUID) = data.values.count { it.userId == userId }
    override fun delete(id: UUID, userId: UUID) = findById(id, userId)?.let { data.remove(id) } != null
    override fun findIdsByStatusBefore(status: CollageStatus, before: Instant, limit: Int) =
        data.values.filter { it.status == status && it.createdAt < before }.map { it.id }.take(limit)
    override fun lockUser(userId: UUID) = Unit
    override fun findImageKeysByUser(userId: UUID) = data.values.filter { it.userId == userId }.mapNotNull { it.imageKey }
    override fun deleteAllByUser(userId: UUID) {
        data.values.removeIf { it.userId == userId }
    }
}

class FakeRenderer : CollageRenderer {
    @Volatile var fail = false
    override suspend fun render(collage: Collage, items: List<ItemImage>): ByteArray {
        if (fail) throw RenderFailedException("boom")
        return byteArrayOf(1, 2, 3)
    }
}

class FakeWardrobeStorage : wardrobe.infrastructure.abstractions.ImageStorage {
    val keys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    override fun put(key: String, contentType: String, content: ByteArray) {
        keys += key
    }
    override fun delete(key: String) {
        keys -= key
    }
    override fun deleteAll(keys: Collection<String>) {
        this.keys -= keys.toSet()
    }
    override fun urlFor(key: String) = "http://fake/$key"
}

class FakeCollageStorage : collage.infrastructure.abstractions.ImageStorage {
    val keys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    override fun put(key: String, contentType: String, content: ByteArray) {
        keys += key
    }
    override fun get(key: String) = byteArrayOf(1)
    override fun delete(key: String) {
        keys -= key
    }
    override fun deleteAll(keys: Collection<String>) {
        this.keys -= keys.toSet()
    }
    override fun urlFor(key: String) = "http://fake/$key"
}
