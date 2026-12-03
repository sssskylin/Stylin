package common.outbox

import java.sql.Connection

/** Writes events into the `outbox` table. Must be called inside the same transaction as the business change. */
class JdbcOutbox(private val connection: () -> Connection) {
    fun add(topic: String, key: String, payload: String) {
        connection().prepareStatement("INSERT INTO outbox (topic, event_key, payload) VALUES (?, ?, ?)").use { st ->
            st.setString(1, topic)
            st.setString(2, key)
            st.setString(3, payload)
            st.executeUpdate()
        }
    }
}
