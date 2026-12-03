package collage.application.contracts

import collage.application.contracts.requests.LayerRequest
import collage.domain.Layer

interface CollageValidator {
    fun title(raw: String): String
    fun canvas(width: Int, height: Int)
    fun layers(raw: List<LayerRequest>): List<Layer>
}
