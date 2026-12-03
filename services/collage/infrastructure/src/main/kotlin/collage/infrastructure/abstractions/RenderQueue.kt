package collage.infrastructure.abstractions

import java.util.UUID

fun interface RenderQueue {
    fun submit(collageId: UUID)
}
