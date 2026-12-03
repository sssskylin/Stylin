package wardrobe.application.contracts.dto


data class BoardWithItemsDto(
    val board: BoardDto,
    val items: List<ItemDto>
)
