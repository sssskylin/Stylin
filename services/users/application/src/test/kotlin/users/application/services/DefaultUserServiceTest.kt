package users.application.services

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import users.application.contracts.mapping.UserMapper
import users.application.contracts.requests.DeleteAccountRequest
import users.application.contracts.requests.LoginRequest
import users.application.contracts.requests.RegisterRequest
import users.domain.AccessToken
import users.domain.User
import users.domain.exceptions.InvalidCredentialsException
import users.domain.exceptions.InvalidUserDataException
import users.infrastructure.abstractions.PasswordHasher
import users.infrastructure.abstractions.TokenIssuer
import users.infrastructure.abstractions.TransactionRunner
import users.infrastructure.abstractions.UserEvents
import users.infrastructure.abstractions.UserLogRepository
import users.infrastructure.abstractions.UserRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class DefaultUserServiceTest {

    private lateinit var users: UserRepository
    private lateinit var logs: UserLogRepository
    private lateinit var hasher: PasswordHasher
    private lateinit var tokens: TokenIssuer
    private lateinit var tx: TransactionRunner
    private lateinit var events: UserEvents
    private lateinit var service: DefaultUserService

    private val now = Instant.parse("2026-06-01T00:00:00Z")
    private val userId = UUID.fromString("00000000-0000-0000-0000-0000000000aa")
    private val user = User(userId, "a@b.co", "alice", "Alice", null, "hash", now)

    @BeforeEach
    fun setUp() {
        users = mockk()
        logs = mockk(relaxed = true)
        hasher = mockk()
        tokens = mockk()
        tx = mockk()
        events = mockk()
        every { tx.inTransaction<Any?>(any()) } answers { firstArg<() -> Any?>().invoke() }
        every { tokens.issue(any()) } returns AccessToken("jwt", now.plusSeconds(60))

        service = DefaultUserService(
            users = users,
            logs = logs,
            hasher = hasher,
            tokens = tokens,
            tx = tx,
            clock = Clock.fixed(now, ZoneOffset.UTC),
            validator = DefaultUserValidator(),
            mapper = UserMapper(),
            events = events,
            ids = { UUID.fromString("00000000-0000-0000-0000-0000000000bb") },
        )
    }

    @Test
    fun `register normalizes email, hashes password and returns a token`() {
        every { hasher.hash("secret123") } returns "hashed"
        every { users.save(any()) } just Runs

        val result = service.register(RegisterRequest(" A@B.CO ", "alice", "Alice", null, "secret123"))

        assertThat(result.user.email).isEqualTo("a@b.co")
        assertThat(result.accessToken).isEqualTo("jwt")
        verify { users.save(match { it.passwordHash == "hashed" }) }
    }

    @Test
    fun `login reads the user inside a transaction`() {
        every { users.findByEmail("a@b.co") } returns user
        every { hasher.matches("secret123", "hash") } returns true

        val result = service.login(LoginRequest("a@b.co", "secret123"))

        assertThat(result.accessToken).isEqualTo("jwt")
        verify(atLeast = 2) { tx.inTransaction<Any?>(any()) }
    }

    @Test
    fun `login with unknown email or wrong password is rejected the same way`() {
        every { users.findByEmail("a@b.co") } returns user
        every { users.findByEmail("x@b.co") } returns null
        every { hasher.matches("wrong", "hash") } returns false

        assertThrows(InvalidCredentialsException::class.java) { service.login(LoginRequest("a@b.co", "wrong")) }
        assertThrows(InvalidCredentialsException::class.java) { service.login(LoginRequest("x@b.co", "whatever")) }
    }

    @Test
    fun `register rejects invalid data before touching the repository`() {
        assertThrows(InvalidUserDataException::class.java) {
            service.register(RegisterRequest("not-an-email", "alice", "Alice", null, "secret123"))
        }
        verify(exactly = 0) { users.save(any()) }
    }

    @Test
    fun `deleteAccount deletes the user and records UserDeleted in the same transaction`() {
        every { users.findById(userId) } returns user
        every { hasher.matches("secret123", "hash") } returns true
        every { users.deleteById(userId) } just Runs
        every { events.userDeleted(userId) } just Runs

        service.deleteAccount(DeleteAccountRequest(userId, "secret123"))

        verifyOrder {
            users.deleteById(userId)
            events.userDeleted(userId)
        }
    }

    @Test
    fun `deleteAccount with wrong password deletes nothing and publishes nothing`() {
        every { users.findById(userId) } returns user
        every { hasher.matches("wrong", "hash") } returns false

        assertThrows(InvalidCredentialsException::class.java) {
            service.deleteAccount(DeleteAccountRequest(userId, "wrong"))
        }
        verify(exactly = 0) { users.deleteById(any()) }
        verify(exactly = 0) { events.userDeleted(any()) }
    }
}
