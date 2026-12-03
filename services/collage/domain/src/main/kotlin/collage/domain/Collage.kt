package collage.domain

import java.time.Instant
import java.util.UUID

data class Collage(
    val id: UUID,
    val userId: UUID,
    val title: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val status: CollageStatus,
    val imageKey: String?,
    val failureReason: String?,
    val layers: List<Layer>,
    val createdAt: Instant,
) {
    fun markReady(key: String) =
        copy(status = CollageStatus.READY, imageKey = key, failureReason = null)

    fun markFailed(reason: String) =
        copy(status = CollageStatus.FAILED, failureReason = reason.take(MAX_REASON_LENGTH))

    private companion object {
        const val MAX_REASON_LENGTH = 500
    }
}
