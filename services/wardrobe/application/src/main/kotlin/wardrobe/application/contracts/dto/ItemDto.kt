package wardrobe.application.contracts.dto


data class ItemDto(
    val id: String,
    val boardId: String,
    val userId: String,
    val title: String,
    val description: String?,
    val imageUrl: String,
    val imageKey: String,
)
