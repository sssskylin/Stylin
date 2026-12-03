package wardrobe.application.contracts.dto


data class BoardDto(
    val id: String,
    val userId: String,
    val title: String,
    val itemCount: Int
)