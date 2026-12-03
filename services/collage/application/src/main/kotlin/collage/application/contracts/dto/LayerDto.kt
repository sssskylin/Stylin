package collage.application.contracts.dto

data class LayerDto(
    val itemId: String,
    val x: Double,
    val y: Double,
    val scale: Double,
    val rotation: Double,
    val zIndex: Int,
)
