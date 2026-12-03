package users.application.contracts.dto


data class UserDto(
    val id: String,
    val email: String,
    val username: String,
    val name: String,
    val bio: String?,
    val createdAt: String,
)