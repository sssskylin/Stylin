package users.presentation

import common.grpc.statusError
import io.grpc.Status
import io.grpc.StatusException
import users.domain.exceptions.EmailAlreadyTakenException
import users.domain.exceptions.InvalidCredentialsException
import users.domain.exceptions.InvalidUserDataException
import users.domain.exceptions.UserNotFoundException
import users.domain.exceptions.UsernameAlreadyTakenException

internal fun mapUsersError(e: Exception): StatusException? = when (e) {
    is InvalidUserDataException -> statusError(Status.INVALID_ARGUMENT, "invalid_user_data", e.message ?: "Invalid data")
    is InvalidCredentialsException -> statusError(Status.UNAUTHENTICATED, "invalid_credentials", "Invalid credentials")
    is UserNotFoundException -> statusError(Status.NOT_FOUND, "user_not_found", "User not found")
    is EmailAlreadyTakenException -> statusError(Status.ALREADY_EXISTS, "email_taken", "Email is already taken")
    is UsernameAlreadyTakenException -> statusError(Status.ALREADY_EXISTS, "username_taken", "Username is already taken")
    else -> null
}
