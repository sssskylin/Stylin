package common.events

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object Topics {
    const val USER_DELETED = "user.deleted"
}

@Serializable
data class UserDeleted(
    val eventId: String,
    val userId: String,
    val occurredAt: String,
) {
    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true }

        fun decode(payload: String): UserDeleted = JSON.decodeFromString(serializer(), payload)
    }
}
