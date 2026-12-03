package users.infrastructure.abstractions

import java.util.UUID

interface UserEvents {
    /** Must be called inside the transaction that deletes the user (transactional outbox). */
    fun userDeleted(userId: UUID)
}
