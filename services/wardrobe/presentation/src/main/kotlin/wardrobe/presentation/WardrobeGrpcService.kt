package wardrobe.presentation

import com.google.protobuf.ByteString
import com.google.protobuf.Empty
import common.grpc.grpcCall
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import stylin.proto.wardrobe.BoardKey
import stylin.proto.wardrobe.BoardList
import stylin.proto.wardrobe.BoardWithItems
import stylin.proto.wardrobe.GetItemsReply
import stylin.proto.wardrobe.GetItemsRequest
import stylin.proto.wardrobe.ItemKey
import stylin.proto.wardrobe.ItemRef
import stylin.proto.wardrobe.RenameBoardRequest
import stylin.proto.wardrobe.ReplaceItemPhotoRequest
import stylin.proto.wardrobe.UpdateItemRequest
import stylin.proto.wardrobe.UserRef
import stylin.proto.wardrobe.WardrobeServiceGrpcKt
import wardrobe.application.contracts.BoardService
import wardrobe.application.contracts.ItemService
import wardrobe.application.contracts.dto.BoardDto
import wardrobe.application.contracts.dto.ItemDto
import wardrobe.application.contracts.requests.CreateBoardRequest as CreateBoardCommand
import wardrobe.application.contracts.requests.CreateItemRequest as CreateItemCommand
import wardrobe.application.contracts.requests.RenameBoardRequest as RenameBoardCommand
import wardrobe.application.contracts.requests.UpdateItemPhotoRequest as UpdatePhotoCommand
import wardrobe.application.contracts.requests.UpdateItemRequest as UpdateItemCommand
import wardrobe.domain.ImageUpload
import wardrobe.domain.exceptions.InvalidWardrobeDataException
import java.util.UUID
import stylin.proto.wardrobe.Board as BoardProto
import stylin.proto.wardrobe.CreateBoardRequest as CreateBoardRequestProto
import stylin.proto.wardrobe.CreateItemRequest as CreateItemRequestProto
import stylin.proto.wardrobe.Item as ItemProto

class WardrobeGrpcService(
    private val boards: BoardService,
    private val items: ItemService,
    private val dbDispatcher: CoroutineDispatcher,
) : WardrobeServiceGrpcKt.WardrobeServiceCoroutineImplBase() {

    private val log = KotlinLogging.logger {}

    override suspend fun listBoards(request: UserRef): BoardList = call {
        BoardList.newBuilder().addAllBoards(boards.list(uuid(request.userId, "user_id")).boards.map { it.toProto() }).build()
    }

    override suspend fun createBoard(request: CreateBoardRequestProto): BoardProto = call {
        boards.create(CreateBoardCommand(uuid(request.userId, "user_id"), request.title)).toProto()
    }

    override suspend fun getBoard(request: BoardKey): BoardWithItems = call {
        val result = boards.get(uuid(request.userId, "user_id"), uuid(request.boardId, "board_id"))
        BoardWithItems.newBuilder().setBoard(result.board.toProto()).addAllItems(result.items.map { it.toProto() }).build()
    }

    override suspend fun renameBoard(request: RenameBoardRequest): BoardProto = call {
        boards.rename(
            RenameBoardCommand(uuid(request.userId, "user_id"), uuid(request.boardId, "board_id"), request.title),
        ).toProto()
    }

    override suspend fun deleteBoard(request: BoardKey): Empty = call {
        boards.delete(uuid(request.userId, "user_id"), uuid(request.boardId, "board_id"))
        Empty.getDefaultInstance()
    }

    override suspend fun createItem(request: CreateItemRequestProto): ItemProto = call {
        items.create(
            CreateItemCommand(
                userId = uuid(request.userId, "user_id"),
                boardId = uuid(request.boardId, "board_id"),
                title = request.title,
                description = request.description.takeIf { request.hasDescription() },
                photo = ImageUpload(request.photo.toByteArray()),
            ),
        ).toProto()
    }

    override suspend fun updateItem(request: UpdateItemRequest): ItemProto = call {
        items.update(
            UpdateItemCommand(
                userId = uuid(request.userId, "user_id"),
                boardId = uuid(request.boardId, "board_id"),
                itemId = uuid(request.itemId, "item_id"),
                title = request.title,
                description = request.description.takeIf { request.hasDescription() },
            ),
        ).toProto()
    }

    override suspend fun replaceItemPhoto(request: ReplaceItemPhotoRequest): ItemProto = call {
        items.replacePhoto(
            UpdatePhotoCommand(
                userId = uuid(request.userId, "user_id"),
                boardId = uuid(request.boardId, "board_id"),
                itemId = uuid(request.itemId, "item_id"),
                photo = ImageUpload(request.photo.toByteArray()),
            ),
        ).toProto()
    }

    override suspend fun deleteItem(request: ItemKey): Empty = call {
        items.delete(uuid(request.userId, "user_id"), uuid(request.boardId, "board_id"), uuid(request.itemId, "item_id"))
        Empty.getDefaultInstance()
    }

    override suspend fun getItems(request: GetItemsRequest): GetItemsReply = call {
        val ids = request.itemIdsList.map { uuid(it, "item_ids") }.toSet()
        val found = items.findByIds(uuid(request.userId, "user_id"), ids)
        GetItemsReply.newBuilder()
            .addAllItems(
                found.map {
                    ItemRef.newBuilder().setId(it.id).setBoardId(it.boardId).setTitle(it.title).setImageKey(it.imageKey).build()
                },
            )
            .build()
    }

    private suspend fun <T> call(block: () -> T): T =
        grpcCall(log, ::mapWardrobeError) { withContext(dbDispatcher) { block() } }

    private fun uuid(raw: String, field: String): UUID =
        runCatching { UUID.fromString(raw) }.getOrNull() ?: throw InvalidWardrobeDataException("$field must be a valid UUID")

    private fun BoardDto.toProto(): BoardProto =
        BoardProto.newBuilder().setId(id).setUserId(userId).setTitle(title).setItemCount(itemCount).build()

    private fun ItemDto.toProto(): ItemProto =
        ItemProto.newBuilder().setId(id).setBoardId(boardId).setUserId(userId).setTitle(title).setImageUrl(imageUrl)
            .apply { description?.let { setDescription(it) } }
            .build()
}
