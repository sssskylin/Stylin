package collage.application.contracts.requests

import java.util.UUID

data class CreateCollageRequest(
    val userId: UUID,
    val title: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val layers: List<LayerRequest>,
)
