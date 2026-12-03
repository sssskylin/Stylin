package collage.infrastructure.abstractions

import java.util.UUID

interface WardrobeClient {
    /** Returns only the items that exist and belong to [userId]. */
    suspend fun getItems(userId: UUID, itemIds: Collection<UUID>): List<ItemImage>
}
