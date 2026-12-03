package collage.infrastructure.abstractions

import collage.domain.Collage
import collage.domain.CollageStatus
import java.time.Instant
import java.util.UUID

interface CollageRepository {
    fun insert(collage: Collage)

    /** Updates status, image key and failure reason. Returns false when the collage no longer exists. */
    fun update(collage: Collage): Boolean
    fun findById(id: UUID, userId: UUID): Collage?
    fun findAnyById(id: UUID): Collage?
    fun findAll(userId: UUID): List<Collage>
    fun countByUser(userId: UUID): Int
    fun delete(id: UUID, userId: UUID): Boolean
    fun findIdsByStatusBefore(status: CollageStatus, before: Instant, limit: Int): List<UUID>

    /** Per-user transaction-scoped lock, so that "count then insert" cannot race. */
    fun lockUser(userId: UUID)

    fun findImageKeysByUser(userId: UUID): List<String>
    fun deleteAllByUser(userId: UUID)
}
