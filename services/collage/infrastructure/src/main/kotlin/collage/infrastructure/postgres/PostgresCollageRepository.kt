package collage.infrastructure.postgres

import collage.domain.Collage
import collage.domain.CollageStatus
import collage.domain.Layer
import collage.infrastructure.JdbcCollageTransactionRunner
import collage.infrastructure.abstractions.CollageRepository
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

class PostgresCollageRepository(
    private val tx: JdbcCollageTransactionRunner,
) : CollageRepository {

    private companion object {
        const val COLUMNS =
            "id, user_id, title, canvas_width, canvas_height, status, image_key, failure_reason, created_at"
    }

    override fun lockUser(userId: UUID) {
        tx.connection().prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))").use { st ->
            st.setString(1, userId.toString())
            st.execute()
        }
    }

    override fun insert(collage: Collage) {
        tx.connection().prepareStatement(
            """
            INSERT INTO collages (id, user_id, title, canvas_width, canvas_height, status, image_key, failure_reason, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
        ).use { st ->
            st.setObject(1, collage.id)
            st.setObject(2, collage.userId)
            st.setString(3, collage.title)
            st.setInt(4, collage.canvasWidth)
            st.setInt(5, collage.canvasHeight)
            st.setString(6, collage.status.name)
            st.setString(7, collage.imageKey)
            st.setString(8, collage.failureReason)
            st.setTimestamp(9, Timestamp.from(collage.createdAt))
            st.executeUpdate()
        }
        insertLayers(collage)
    }

    private fun insertLayers(collage: Collage) {
        tx.connection().prepareStatement(
            """
            INSERT INTO collage_layers (collage_id, position, item_id, x, y, scale, rotation, z_index)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
        ).use { st ->
            collage.layers.forEachIndexed { index, layer ->
                st.setObject(1, collage.id)
                st.setInt(2, index)
                st.setObject(3, layer.itemId)
                st.setDouble(4, layer.x)
                st.setDouble(5, layer.y)
                st.setDouble(6, layer.scale)
                st.setDouble(7, layer.rotation)
                st.setInt(8, layer.zIndex)
                st.addBatch()
            }
            st.executeBatch()
        }
    }

    override fun update(collage: Collage): Boolean =
        tx.connection().prepareStatement(
            """
            UPDATE collages
            SET status = ?, image_key = ?, failure_reason = ?, updated_at = now()
            WHERE id = ? AND user_id = ?
            """.trimIndent(),
        ).use { st ->
            st.setString(1, collage.status.name)
            st.setString(2, collage.imageKey)
            st.setString(3, collage.failureReason)
            st.setObject(4, collage.id)
            st.setObject(5, collage.userId)
            st.executeUpdate() > 0
        }

    override fun findById(id: UUID, userId: UUID): Collage? =
        findOne("SELECT $COLUMNS FROM collages WHERE id = ? AND user_id = ?") { st ->
            st.setObject(1, id)
            st.setObject(2, userId)
        }

    override fun findAnyById(id: UUID): Collage? =
        findOne("SELECT $COLUMNS FROM collages WHERE id = ?") { st -> st.setObject(1, id) }

    private fun findOne(sql: String, bind: (PreparedStatement) -> Unit): Collage? {
        val row = tx.connection().prepareStatement(sql).use { st ->
            bind(st)
            st.executeQuery().use { rs -> if (rs.next()) rs.toCollage() else null }
        } ?: return null
        return row.copy(layers = loadLayers(listOf(row.id))[row.id].orEmpty())
    }

    override fun findAll(userId: UUID): List<Collage> {
        val rows = tx.connection().prepareStatement(
            "SELECT $COLUMNS FROM collages WHERE user_id = ? ORDER BY created_at DESC",
        ).use { st ->
            st.setObject(1, userId)
            st.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.toCollage()) } }
        }
        if (rows.isEmpty()) return rows
        val layers = loadLayers(rows.map { it.id })
        return rows.map { it.copy(layers = layers[it.id].orEmpty()) }
    }

    private fun loadLayers(ids: Collection<UUID>): Map<UUID, List<Layer>> {
        val connection = tx.connection()
        val array = connection.createArrayOf("uuid", ids.toTypedArray())
        return connection.prepareStatement(
            """
            SELECT collage_id, item_id, x, y, scale, rotation, z_index
            FROM collage_layers
            WHERE collage_id = ANY(?)
            ORDER BY collage_id, position
            """.trimIndent(),
        ).use { st ->
            st.setArray(1, array)
            st.executeQuery().use { rs ->
                buildMap<UUID, MutableList<Layer>> {
                    while (rs.next()) {
                        val layer = Layer(
                            itemId = rs.getObject("item_id", UUID::class.java),
                            x = rs.getDouble("x"),
                            y = rs.getDouble("y"),
                            scale = rs.getDouble("scale"),
                            rotation = rs.getDouble("rotation"),
                            zIndex = rs.getInt("z_index"),
                        )
                        getOrPut(rs.getObject("collage_id", UUID::class.java)) { mutableListOf() }.add(layer)
                    }
                }
            }
        }
    }

    override fun countByUser(userId: UUID): Int =
        tx.connection().prepareStatement("SELECT count(*) FROM collages WHERE user_id = ?").use { st ->
            st.setObject(1, userId)
            st.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
        }

    override fun delete(id: UUID, userId: UUID): Boolean =
        tx.connection().prepareStatement("DELETE FROM collages WHERE id = ? AND user_id = ?").use { st ->
            st.setObject(1, id)
            st.setObject(2, userId)
            st.executeUpdate() > 0
        }

    override fun findIdsByStatusBefore(status: CollageStatus, before: Instant, limit: Int): List<UUID> =
        tx.connection().prepareStatement(
            "SELECT id FROM collages WHERE status = ? AND created_at < ? ORDER BY created_at LIMIT ?",
        ).use { st ->
            st.setString(1, status.name)
            st.setTimestamp(2, Timestamp.from(before))
            st.setInt(3, limit)
            st.executeQuery().use { rs ->
                buildList { while (rs.next()) add(rs.getObject(1, UUID::class.java)) }
            }
        }

    override fun findImageKeysByUser(userId: UUID): List<String> =
        tx.connection().prepareStatement("SELECT image_key FROM collages WHERE user_id = ? AND image_key IS NOT NULL").use { st ->
            st.setObject(1, userId)
            st.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
        }

    override fun deleteAllByUser(userId: UUID) {
        tx.connection().prepareStatement("DELETE FROM collages WHERE user_id = ?").use { st ->
            st.setObject(1, userId)
            st.executeUpdate()
        }
    }

    private fun ResultSet.toCollage() = Collage(
        id = getObject("id", UUID::class.java),
        userId = getObject("user_id", UUID::class.java),
        title = getString("title"),
        canvasWidth = getInt("canvas_width"),
        canvasHeight = getInt("canvas_height"),
        status = CollageStatus.valueOf(getString("status")),
        imageKey = getString("image_key"),
        failureReason = getString("failure_reason"),
        layers = emptyList(),
        createdAt = getTimestamp("created_at").toInstant(),
    )
}
