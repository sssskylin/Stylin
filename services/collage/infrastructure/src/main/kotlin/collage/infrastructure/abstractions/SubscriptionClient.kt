package collage.infrastructure.abstractions

import java.util.UUID

interface SubscriptionClient {
    /** Maximum number of collages for the user; [Int.MAX_VALUE] means unlimited. */
    suspend fun maxOutfits(userId: UUID): Int
}
