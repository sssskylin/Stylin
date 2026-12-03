package collage.infrastructure.abstractions

import collage.domain.Collage

interface CollageRenderer {
    /** Returns PNG bytes. Downloads item images concurrently. */
    suspend fun render(collage: Collage, items: List<ItemImage>): ByteArray
}
