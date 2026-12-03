package users.infrastructure

import common.events.Topics
import common.events.UserDeleted
import common.outbox.JdbcOutbox
import users.infrastructure.abstractions.UserEvents
import java.time.Clock
import java.util.UUID

class OutboxUserEvents(
    private val outbox: JdbcOutbox,
    private val clock: Clock,
    private val ids: () -> UUID = UUID::randomUUID,
) : UserEvents {

    override fun userDeleted(userId: UUID) {
        val event = UserDeleted(ids().toString(), userId.toString(), clock.instant().toString())
        outbox.add(Topics.USER_DELETED, userId.toString(), event.encode())
    }
}
