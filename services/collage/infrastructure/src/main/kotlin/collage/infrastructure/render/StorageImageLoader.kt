package collage.infrastructure.render

import collage.domain.exceptions.RenderFailedException
import collage.infrastructure.abstractions.ImageStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** Reads item photos straight from the shared bucket (the wardrobe service only hands out keys). */
class StorageImageLoader(
    private val storage: ImageStorage,
    private val maxBytes: Int,
) {
    suspend fun load(key: String): BufferedImage {
        val bytes = withContext(Dispatchers.IO) { storage.get(key) }
        if (bytes.size > maxBytes) throw RenderFailedException("Item image is larger than $maxBytes bytes")
        return withContext(Dispatchers.Default) {
            ImageIO.read(ByteArrayInputStream(bytes)) ?: throw RenderFailedException("Unsupported image format")
        }
    }
}
