package collage.infrastructure.grpc

import collage.infrastructure.abstractions.ItemImage
import collage.infrastructure.abstractions.WardrobeClient
import common.grpc.remote
import stylin.proto.wardrobe.GetItemsRequest
import stylin.proto.wardrobe.WardrobeServiceGrpcKt
import java.util.UUID
import java.util.concurrent.TimeUnit

class GrpcWardrobeClient(
    private val stub: WardrobeServiceGrpcKt.WardrobeServiceCoroutineStub,
    private val timeoutMs: Long = 2_000,
    private val attempts: Int = 3,
) : WardrobeClient {

    override suspend fun getItems(userId: UUID, itemIds: Collection<UUID>): List<ItemImage> {
        val request = GetItemsRequest.newBuilder()
            .setUserId(userId.toString())
            .addAllItemIds(itemIds.map { it.toString() })
            .build()
        val response = remote("wardrobe", timeoutMs, attempts) { ms ->
            stub.withDeadlineAfter(ms, TimeUnit.MILLISECONDS).getItems(request)
        }
        return response.itemsList.map {
            ItemImage(UUID.fromString(it.id), it.title.ifBlank { null }, it.imageKey)
        }
    }
}
