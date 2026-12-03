package collage.application.contracts.dto

data class CollageDto(
    val id: String,
    val userId: String,
    val title: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val status: String,
    val imageUrl: String?,
    val failureReason: String?,
    val layers: List<LayerDto>,
    val createdAt: String,
)
