package gateway

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import stylin.proto.collage.CreateCollageRequest
import stylin.proto.collage.DeleteCollageRequest
import stylin.proto.collage.GetCollageRequest
import stylin.proto.collage.ListCollagesRequest
import stylin.proto.subscription.GetSubscriptionRequest
import stylin.proto.subscription.ProviderEventRequest
import stylin.proto.users.DeleteAccountRequest
import stylin.proto.users.GetLogsRequest
import stylin.proto.users.LoginRequest
import stylin.proto.users.RegisterRequest
import stylin.proto.users.UpdateBioRequest
import stylin.proto.users.UpdateEmailRequest
import stylin.proto.users.UpdateNameRequest
import stylin.proto.users.UpdateUsernameRequest
import stylin.proto.users.UserRef
import stylin.proto.wardrobe.BoardKey
import stylin.proto.wardrobe.CreateBoardRequest
import stylin.proto.wardrobe.CreateItemRequest
import stylin.proto.wardrobe.ItemKey
import stylin.proto.wardrobe.RenameBoardRequest
import stylin.proto.wardrobe.ReplaceItemPhotoRequest
import stylin.proto.wardrobe.UpdateItemRequest
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import stylin.proto.wardrobe.UserRef as WardrobeUserRef

private fun io.ktor.server.application.ApplicationCall.pathParam(name: String): String =
    parameters[name] ?: throw io.ktor.server.plugins.BadRequestException("Missing path parameter '$name'")

fun Route.authRoutes(b: Backends) {
    route("/auth") {
        post("/register") {
            val req = call.receiveProto(RegisterRequest.newBuilder()).build()
            call.respondProto(b.users.withDeadlineAfter(Backends.WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS).register(req), HttpStatusCode.Created)
        }
        post("/login") {
            val req = call.receiveProto(LoginRequest.newBuilder()).build()
            call.respondProto(b.users.withDeadlineAfter(Backends.WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS).login(req))
        }
    }
}

fun Route.userRoutes(b: Backends) {
    fun stub() = b.users.withDeadlineAfter(Backends.WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    route("/users/me") {
        get {
            val req = UserRef.newBuilder().setUserId(call.userId).build()
            call.respondProto(read { b.users.withDeadlineAfter(Backends.READ_TIMEOUT_MS, TimeUnit.MILLISECONDS).getUser(req) })
        }
        get("/logs") {
            val limit = call.request.queryParameters["limit"]?.let {
                it.toIntOrNull() ?: throw io.ktor.server.plugins.BadRequestException("Query parameter 'limit' must be an integer")
            } ?: 0
            val req = GetLogsRequest.newBuilder().setUserId(call.userId).setLimit(limit).build()
            call.respondProto(read { b.users.withDeadlineAfter(Backends.READ_TIMEOUT_MS, TimeUnit.MILLISECONDS).getLogs(req) })
        }
        put("/email") {
            val req = call.receiveProto(UpdateEmailRequest.newBuilder()).setUserId(call.userId).build()
            call.respondProto(stub().updateEmail(req))
        }
        put("/username") {
            val req = call.receiveProto(UpdateUsernameRequest.newBuilder()).setUserId(call.userId).build()
            call.respondProto(stub().updateUsername(req))
        }
        put("/name") {
            val req = call.receiveProto(UpdateNameRequest.newBuilder()).setUserId(call.userId).build()
            call.respondProto(stub().updateName(req))
        }
        put("/bio") {
            val req = call.receiveProto(UpdateBioRequest.newBuilder()).setUserId(call.userId).build()
            call.respondProto(stub().updateBio(req))
        }
        delete {
            val req = call.receiveProto(DeleteAccountRequest.newBuilder()).setUserId(call.userId).build()
            stub().deleteAccount(req)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}

fun Route.boardRoutes(b: Backends) {
    fun reads() = b.wardrobe.withDeadlineAfter(Backends.READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    fun writes() = b.wardrobe.withDeadlineAfter(Backends.WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    route("/boards") {
        get {
            val req = WardrobeUserRef.newBuilder().setUserId(call.userId).build()
            call.respondProto(read { reads().listBoards(req) })
        }
        post {
            val req = call.receiveProto(CreateBoardRequest.newBuilder()).setUserId(call.userId).build()
            call.respondProto(writes().createBoard(req), HttpStatusCode.Created)
        }
        route("/{boardId}") {
            get {
                val req = BoardKey.newBuilder().setUserId(call.userId).setBoardId(call.pathParam("boardId")).build()
                call.respondProto(read { reads().getBoard(req) })
            }
            patch {
                val req = call.receiveProto(RenameBoardRequest.newBuilder())
                    .setUserId(call.userId).setBoardId(call.pathParam("boardId")).build()
                call.respondProto(writes().renameBoard(req))
            }
            delete {
                val req = BoardKey.newBuilder().setUserId(call.userId).setBoardId(call.pathParam("boardId")).build()
                writes().deleteBoard(req)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

fun Route.itemRoutes(b: Backends) {
    fun writes() = b.wardrobe.withDeadlineAfter(Backends.WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    fun uploads() = b.wardrobe.withDeadlineAfter(Backends.UPLOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    route("/boards/{boardId}/items") {
        post {
            val req = call.receiveProto(CreateItemRequest.newBuilder())
                .setUserId(call.userId).setBoardId(call.pathParam("boardId")).build()
            call.respondProto(uploads().createItem(req), HttpStatusCode.Created)
        }
        route("/{itemId}") {
            patch {
                val req = call.receiveProto(UpdateItemRequest.newBuilder())
                    .setUserId(call.userId).setBoardId(call.pathParam("boardId")).setItemId(call.pathParam("itemId")).build()
                call.respondProto(writes().updateItem(req))
            }
            put("/photo") {
                val req = call.receiveProto(ReplaceItemPhotoRequest.newBuilder())
                    .setUserId(call.userId).setBoardId(call.pathParam("boardId")).setItemId(call.pathParam("itemId")).build()
                call.respondProto(uploads().replaceItemPhoto(req))
            }
            delete {
                val req = ItemKey.newBuilder()
                    .setUserId(call.userId).setBoardId(call.pathParam("boardId")).setItemId(call.pathParam("itemId")).build()
                writes().deleteItem(req)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

fun Route.collageRoutes(b: Backends) {
    fun reads() = b.collage.withDeadlineAfter(Backends.READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    fun writes() = b.collage.withDeadlineAfter(Backends.UPLOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
    route("/collages") {
        get {
            val req = ListCollagesRequest.newBuilder().setUserId(call.userId).build()
            call.respondProto(read { reads().listCollages(req) })
        }
        // Returns 201 immediately with status RENDERING; poll GET /collages/{id} until READY or FAILED.
        post {
            val req = call.receiveProto(CreateCollageRequest.newBuilder()).setUserId(call.userId).build()
            call.respondProto(writes().createCollage(req), HttpStatusCode.Created)
        }
        route("/{collageId}") {
            get {
                val req = GetCollageRequest.newBuilder().setUserId(call.userId).setCollageId(call.pathParam("collageId")).build()
                call.respondProto(read { reads().getCollage(req) })
            }
            delete {
                val req = DeleteCollageRequest.newBuilder().setUserId(call.userId).setCollageId(call.pathParam("collageId")).build()
                writes().deleteCollage(req)
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}

fun Route.subscriptionRoutes(b: Backends) {
    get("/subscription/me") {
        val req = GetSubscriptionRequest.newBuilder().setUserId(call.userId).build()
        call.respondProto(read { b.subscription.withDeadlineAfter(Backends.READ_TIMEOUT_MS, TimeUnit.MILLISECONDS).getSubscription(req) })
    }
}

fun Route.subscriptionWebhookRoute(b: Backends, secret: String) {
    post("/subscription/webhook") {
        val provided = call.request.header("X-Webhook-Secret")
        if (!constantTimeEquals(provided, secret)) {
            call.respondError(HttpStatusCode.Unauthorized, "unauthorized", "Invalid webhook secret")
            return@post
        }
        val req = call.receiveProto(ProviderEventRequest.newBuilder()).build()
        b.subscription.withDeadlineAfter(Backends.WRITE_TIMEOUT_MS, TimeUnit.MILLISECONDS).applyProviderEvent(req)
        call.respond(HttpStatusCode.NoContent)
    }
}

private fun constantTimeEquals(provided: String?, expected: String): Boolean =
    provided != null && MessageDigest.isEqual(provided.toByteArray(), expected.toByteArray())
