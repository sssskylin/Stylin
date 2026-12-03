package wardrobe.infrastructure.abstractions

import java.util.UUID

fun interface ItemQuota {
    fun maxItems(userId: UUID): Int
}
