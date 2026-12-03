package collage.application.services

import collage.application.contracts.CollageValidator
import collage.application.contracts.requests.LayerRequest
import collage.domain.Layer
import collage.domain.exceptions.InvalidCollageDataException
import java.util.UUID

class DefaultCollageValidator : CollageValidator {

    private companion object {
        const val TITLE_MAX = 100
        const val CANVAS_MIN = 100
        const val CANVAS_MAX = 4000
        const val LAYERS_MAX = 20
        const val SCALE_MIN = 0.05
        const val SCALE_MAX = 10.0
    }

    override fun title(raw: String): String {
        val v = raw.trim()
        if (v.isEmpty() || v.length > TITLE_MAX) invalid("Title must be 1-$TITLE_MAX characters")
        return v
    }

    override fun canvas(width: Int, height: Int) {
        if (width !in CANVAS_MIN..CANVAS_MAX || height !in CANVAS_MIN..CANVAS_MAX) {
            invalid("Canvas sides must be $CANVAS_MIN-$CANVAS_MAX px")
        }
    }

    override fun layers(raw: List<LayerRequest>): List<Layer> {
        if (raw.isEmpty() || raw.size > LAYERS_MAX) invalid("Collage must have 1-$LAYERS_MAX layers")
        return raw.map { l ->
            val itemId = runCatching { UUID.fromString(l.itemId) }.getOrNull()
                ?: invalid("Layer itemId must be a valid UUID")
            if (!l.x.isFinite() || !l.y.isFinite() || !l.rotation.isFinite()) invalid("Layer position must be finite")
            if (!l.scale.isFinite() || l.scale !in SCALE_MIN..SCALE_MAX) {
                invalid("Layer scale must be $SCALE_MIN-$SCALE_MAX")
            }
            Layer(itemId, l.x, l.y, l.scale, l.rotation, l.zIndex)
        }
    }

    private fun invalid(message: String): Nothing = throw InvalidCollageDataException(message)
}
