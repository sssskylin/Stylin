package users.application.contracts.dto


data class AuthDto(
    val user: UserDto,
    val accessToken: String,
    val expiresAt: String,
)