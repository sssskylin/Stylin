package collage.presentation

import collage.application.contracts.CollageService
import collage.application.contracts.dto.CollageDto
import collage.application.contracts.requests.LayerRequest
import collage.domain.CollageStatus
import collage.domain.exceptions.InvalidCollageDataException
import com.google.protobuf.Empty
import io.github.oshai.kotlinlogging.KotlinLogging
import common.grpc.grpcCall
import stylin.proto.collage.CollageReply
import stylin.proto.collage.CollageServiceGrpcKt
import stylin.proto.collage.DeleteCollageRequest
import stylin.proto.collage.GetCollageRequest
import stylin.proto.collage.ListCollagesReply
import stylin.proto.collage.ListCollagesRequest
import java.util.UUID
import collage.application.contracts.requests.CreateCollageRequest as CreateCollageCommand
import stylin.proto.collage.CollageStatus as CollageStatusProto
import stylin.proto.collage.CreateCollageRequest as CreateCollageRequestProto
import stylin.proto.collage.Layer as LayerProto

class CollageGrpcService(
    private val collages: CollageService,
) : CollageServiceGrpcKt.CollageServiceCoroutineImplBase() {

    private val log = KotlinLogging.logger {}

    override suspend fun createCollage(request: CreateCollageRequestProto): CollageReply = handle {
        val command = CreateCollageCommand(
            userId = uuid(request.userId, "user_id"),
            title = request.title,
            canvasWidth = request.canvasWidth,
            canvasHeight = request.canvasHeight,
            layers = request.layersList.map {
                LayerRequest(it.itemId, it.x, it.y, it.scale, it.rotation, it.zIndex)
            },
        )
        collages.create(command).toProto()
    }

    override suspend fun getCollage(request: GetCollageRequest): CollageReply = handle {
        collages.get(uuid(request.userId, "user_id"), uuid(request.collageId, "collage_id")).toProto()
    }

    override suspend fun listCollages(request: ListCollagesRequest): ListCollagesReply = handle {
        val list = collages.list(uuid(request.userId, "user_id"))
        ListCollagesReply.newBuilder().addAllCollages(list.collages.map { it.toProto() }).build()
    }

    override suspend fun deleteCollage(request: DeleteCollageRequest): Empty = handle {
        collages.delete(uuid(request.userId, "user_id"), uuid(request.collageId, "collage_id"))
        Empty.getDefaultInstance()
    }

    private suspend fun <T> handle(block: suspend () -> T): T = grpcCall(log, ::mapCollageError, block)

    private fun uuid(raw: String, field: String): UUID =
        runCatching { UUID.fromString(raw) }.getOrNull()
            ?: throw InvalidCollageDataException("$field must be a valid UUID")

    private fun CollageDto.toProto(): CollageReply {
        val builder = CollageReply.newBuilder()
            .setId(id)
            .setUserId(userId)
            .setTitle(title)
            .setCanvasWidth(canvasWidth)
            .setCanvasHeight(canvasHeight)
            .setStatus(
                when (CollageStatus.valueOf(status)) {
                    CollageStatus.RENDERING -> CollageStatusProto.COLLAGE_STATUS_RENDERING
                    CollageStatus.READY -> CollageStatusProto.COLLAGE_STATUS_READY
                    CollageStatus.FAILED -> CollageStatusProto.COLLAGE_STATUS_FAILED
                },
            )
            .setCreatedAt(createdAt)
            .addAllLayers(
                layers.map {
                    LayerProto.newBuilder()
                        .setItemId(it.itemId).setX(it.x).setY(it.y)
                        .setScale(it.scale).setRotation(it.rotation).setZIndex(it.zIndex)
                        .build()
                },
            )
        imageUrl?.let { builder.setImageUrl(it) }
        failureReason?.let { builder.setFailureReason(it) }
        return builder.build()
    }
}
