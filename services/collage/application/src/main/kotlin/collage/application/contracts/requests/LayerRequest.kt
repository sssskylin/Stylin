package collage.application.contracts.requests

data class LayerRequest(
    val itemId: String,
    val x: Double,
    val y: Double,
    val scale: Double = 1.0,
    val rotation: Double = 0.0,
    val zIndex: Int = 0,
)
