package collage.domain.exceptions

import java.util.UUID

class ItemsNotAvailableException(val itemIds: Set<UUID>) :
    CollageException("Items not found in your wardrobe: ${itemIds.joinToString()}")
