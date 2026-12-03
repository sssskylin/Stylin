package collage.application.contracts.mapping

import collage.application.contracts.dto.CollageDto
import collage.application.contracts.dto.LayerDto
import collage.domain.Collage
import collage.domain.Layer
import collage.infrastructure.abstractions.ImageStorage

class CollageMapper(private val storage: ImageStorage) {

    fun toDto(collage: Collage) = CollageDto(
        id = collage.id.toString(),
        userId = collage.userId.toString(),
        title = collage.title,
        canvasWidth = collage.canvasWidth,
        canvasHeight = collage.canvasHeight,
        status = collage.status.name,
        imageUrl = collage.imageKey?.let(storage::urlFor),
        failureReason = collage.failureReason,
        layers = collage.layers.map(::toDto),
        createdAt = collage.createdAt.toString(),
    )

    fun toDto(layer: Layer) = LayerDto(
        itemId = layer.itemId.toString(),
        x = layer.x,
        y = layer.y,
        scale = layer.scale,
        rotation = layer.rotation,
        zIndex = layer.zIndex,
    )
}
