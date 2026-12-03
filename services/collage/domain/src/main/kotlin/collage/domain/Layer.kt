package collage.domain

import java.util.UUID

data class Layer(
    val itemId: UUID,
    val x: Double,
    val y: Double,
    val scale: Double,
    val rotation: Double,
    val zIndex: Int,
)
