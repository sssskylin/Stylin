package users.presentation

import common.grpc.grpcCall
import com.google.protobuf.Empty
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import stylin.proto.users.AuthReply
import stylin.proto.users.DeleteAccountRequest
import stylin.proto.users.GetLogsRequest
import stylin.proto.users.LogEntry
import stylin.proto.users.LogsReply
import stylin.proto.users.UpdateBioRequest
import stylin.proto.users.UpdateEmailRequest
import stylin.proto.users.UpdateNameRequest
import stylin.proto.users.UpdateUsernameRequest
import stylin.proto.users.UserRef
import stylin.proto.users.UserReply
import stylin.proto.users.UsersServiceGrpcKt
import users.application.contracts.UserService
import users.application.contracts.dto.AuthDto
import users.application.contracts.dto.UserDto
import users.application.contracts.requests.ChangeBioRequest
import users.application.contracts.requests.ChangeEmailRequest
import users.application.contracts.requests.ChangeNameRequest
import users.application.contracts.requests.ChangeUsernameRequest
import users.application.contracts.requests.DeleteAccountRequest as DeleteAccountCommand
import users.application.contracts.requests.LoginRequest as LoginCommand
import users.application.contracts.requests.RegisterRequest as RegisterCommand
import users.domain.exceptions.InvalidCredentialsException
import users.domain.exceptions.InvalidUserDataException
import java.util.UUID
import stylin.proto.users.LoginRequest as LoginRequestProto
import stylin.proto.users.RegisterRequest as RegisterRequestProto

class UsersGrpcService(
    private val users: UserService,
    private val dbDispatcher: CoroutineDispatcher,
) : UsersServiceGrpcKt.UsersServiceCoroutineImplBase() {

    private val log = KotlinLogging.logger {}

    override suspend fun register(request: RegisterRequestProto): AuthReply = call {
        users.register(
            RegisterCommand(request.email, request.username, request.name, request.bio.takeIf { request.hasBio() }, request.password),
        ).toProto()
    }

    override suspend fun login(request: LoginRequestProto): AuthReply = call {
        try {
            users.login(LoginCommand(request.email, request.password)).toProto()
        } catch (e: InvalidUserDataException) {
            // Do not reveal which part of the credentials was malformed.
            throw InvalidCredentialsException()
        }
    }

    override suspend fun getUser(request: UserRef): UserReply = call { users.getUserInfo(uuid(request.userId)).toProto() }

    override suspend fun getLogs(request: GetLogsRequest): LogsReply = call {
        val limit = if (request.limit == 0) DEFAULT_LOGS_LIMIT else request.limit
        val logs = users.logs(uuid(request.userId), limit).logs
        LogsReply.newBuilder()
            .addAllLogs(logs.map { LogEntry.newBuilder().setId(it.id).setType(it.type).setCreatedAt(it.createdAt).build() })
            .build()
    }

    override suspend fun updateEmail(request: UpdateEmailRequest): UserReply = call {
        users.updateEmail(ChangeEmailRequest(uuid(request.userId), request.newEmail, request.currentPassword)).toProto()
    }

    override suspend fun updateUsername(request: UpdateUsernameRequest): UserReply = call {
        users.updateUsername(ChangeUsernameRequest(uuid(request.userId), request.newUsername)).toProto()
    }

    override suspend fun updateName(request: UpdateNameRequest): UserReply = call {
        users.updateName(ChangeNameRequest(uuid(request.userId), request.newName)).toProto()
    }

    override suspend fun updateBio(request: UpdateBioRequest): UserReply = call {
        users.updateBio(ChangeBioRequest(uuid(request.userId), request.newBio.takeIf { request.hasNewBio() })).toProto()
    }

    override suspend fun deleteAccount(request: DeleteAccountRequest): Empty = call {
        users.deleteAccount(DeleteAccountCommand(uuid(request.userId), request.currentPassword))
        Empty.getDefaultInstance()
    }

    /** Service methods are blocking JDBC calls: run them on the bounded DB dispatcher. */
    private suspend fun <T> call(block: () -> T): T =
        grpcCall(log, ::mapUsersError) { withContext(dbDispatcher) { block() } }

    private fun uuid(raw: String): UUID =
        runCatching { UUID.fromString(raw) }.getOrNull() ?: throw InvalidUserDataException("user_id must be a valid UUID")

    private fun UserDto.toProto(): UserReply =
        UserReply.newBuilder().setId(id).setEmail(email).setUsername(username).setName(name).setCreatedAt(createdAt)
            .apply { bio?.let { setBio(it) } }
            .build()

    private fun AuthDto.toProto(): AuthReply =
        AuthReply.newBuilder().setUser(user.toProto()).setAccessToken(accessToken).setExpiresAt(expiresAt).build()

    private companion object {
        const val DEFAULT_LOGS_LIMIT = 50
    }
}
