package collage.infrastructure.render

import collage.domain.Collage
import collage.domain.exceptions.RenderFailedException
import collage.infrastructure.abstractions.CollageRenderer
import collage.infrastructure.abstractions.ItemImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class Java2dCollageRenderer(private val loader: StorageImageLoader) : CollageRenderer {

    override suspend fun render(collage: Collage, items: List<ItemImage>): ByteArray = coroutineScope {
        val keys = items.associate { it.id to it.key }

        // All images are downloaded in parallel; the first failure cancels the remaining downloads.
        val images = collage.layers.map { it.itemId }.distinct()
            .map { id ->
                async {
                    val key = keys[id] ?: throw RenderFailedException("Item $id has no image")
                    id to loader.load(key)
                }
            }
            .awaitAll()
            .toMap()

        withContext(Dispatchers.Default) { compose(collage, images) }
    }

    private fun compose(collage: Collage, images: Map<java.util.UUID, BufferedImage>): ByteArray {
        val canvas = BufferedImage(collage.canvasWidth, collage.canvasHeight, BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.color = Color.WHITE
            g.fillRect(0, 0, collage.canvasWidth, collage.canvasHeight)

            for (layer in collage.layers.sortedBy { it.zIndex }) {
                val image = images.getValue(layer.itemId)
                val transform = AffineTransform().apply {
                    translate(layer.x, layer.y)
                    rotate(
                        Math.toRadians(layer.rotation),
                        image.width * layer.scale / 2,
                        image.height * layer.scale / 2,
                    )
                    scale(layer.scale, layer.scale)
                }
                g.drawImage(image, transform, null)
            }
        } finally {
            g.dispose()
        }
        return ByteArrayOutputStream().use { out ->
            ImageIO.write(canvas, "png", out)
            out.toByteArray()
        }
    }
}
