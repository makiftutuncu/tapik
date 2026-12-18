package dev.akif.tapik.test.fixtures.library.books

import dev.akif.tapik.MediaType
import dev.akif.tapik.common.server.matchesRequestMediaType
import dev.akif.tapik.common.server.selectResponseMediaType
import dev.akif.tapik.target.ktor.server.decodeRequest
import dev.akif.tapik.target.ktor.server.handleTapikCall
import dev.akif.tapik.target.ktor.server.ktorAccept
import dev.akif.tapik.target.ktor.server.ktorContentType
import dev.akif.tapik.target.ktor.server.ktorNotAcceptable
import dev.akif.tapik.target.ktor.server.ktorQueryValues
import dev.akif.tapik.target.ktor.server.ktorUnsupportedMediaType
import dev.akif.tapik.target.ktor.server.receiveTapikBody
import dev.akif.tapik.target.ktor.server.requireKtorInput
import dev.akif.tapik.target.ktor.server.respondTapik
import dev.akif.tapik.test.fixtures.library.AuthorId
import dev.akif.tapik.test.fixtures.library.BookId
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.CreateBook
import io.ktor.http.HttpMethod
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.route
import java.util.UUID

public interface BooksServer {
    public val booksApi: Books
        get() = Books

    /** List books */
    public suspend fun list(
        xRequestId: UUID,
        page: Int = booksApi.list.uri.queries._1.presence.value,
        authorId: List<AuthorId>? = null
    ): ListResponse

    /** Get a book */
    public suspend fun get(
        bookId: BookId,
        xRequestId: UUID
    ): GetResponse

    /** Create a book */
    public suspend fun create(
        xRequestId: UUID,
        body: CreateBook
    ): CreateResponse
}

public fun Route.booksRoutes(handler: BooksServer) {
    route("/books", HttpMethod.Get) {
        handle { handleList(handler, call) }
    }

    route("/books/{tapik.path1}", HttpMethod.Get) {
        handle { handleGet(handler, call) }
    }

    route("/books", HttpMethod.Post) {
        handle { handleCreate(handler, call) }
    }
}

private suspend fun handleList(
    handler: BooksServer,
    call: RoutingCall
) = handleTapikCall(call) {
    val booksApi: Books = handler.booksApi
    val pageRaw = call.request.ktorQueryValues("page")?.first()
    val authorIdRaw = call.request.ktorQueryValues("authorId")
    val xRequestIdRaw = requireKtorInput(call.request.headers["X-Request-Id"], "Books.list", "header", "X-Request-Id")
    val accept = ktorAccept(call.request.headers)
    val page = pageRaw?.let { raw -> decodeRequest(booksApi.list.uri.queries._1.format, raw, "Books.list query page") } ?: booksApi.list.uri.queries._1.presence.value
    val authorId = authorIdRaw?.let { raw -> decodeRequest(booksApi.list.uri.queries._2.format, raw, "Books.list query authorId") }
    val xRequestId = decodeRequest(booksApi.list.headers._1.format, xRequestIdRaw, "Books.list header X-Request-Id")
    val response =
        handler.list(
            xRequestId = xRequestId,
            page = page,
            authorId = authorId
        )

    when (response) {
        is ListResponse.Ok -> {
            val headers = emptyMap<String, List<String>>()
            val encodedBody =
                when (selectResponseMediaType(accept, listOf(booksApi.list.outputs._1.bodies._1.mediaType))) {
                    booksApi.list.outputs._1.bodies._1.mediaType -> booksApi.list.outputs._1.bodies._1.mediaType to booksApi.list.outputs._1.bodies._1.format.encode(response.body)
                    else -> ktorNotAcceptable(accept, "Books.list")
                }
            call.respondTapik(200, headers, encodedBody)
        }
    }
}

private suspend fun handleGet(
    handler: BooksServer,
    call: RoutingCall
) = handleTapikCall(call) {
    val booksApi: Books = handler.booksApi
    val bookIdRaw = requireKtorInput(call.pathParameters["tapik.path1"], "Books.get", "path", "bookId")
    val xRequestIdRaw = requireKtorInput(call.request.headers["X-Request-Id"], "Books.get", "header", "X-Request-Id")
    val accept = ktorAccept(call.request.headers)
    val bookId = decodeRequest(booksApi.get.uri.paths._1.format, bookIdRaw, "Books.get path bookId")
    val xRequestId = decodeRequest(booksApi.get.headers._1.format, xRequestIdRaw, "Books.get header X-Request-Id")
    val response =
        handler.get(
            bookId = bookId,
            xRequestId = xRequestId
        )

    when (response) {
        is GetResponse.Ok -> {
            val headers = emptyMap<String, List<String>>()
            val encodedBody =
                when (selectResponseMediaType(accept, listOf(booksApi.get.outputs._1.bodies._1.mediaType))) {
                    booksApi.get.outputs._1.bodies._1.mediaType -> booksApi.get.outputs._1.bodies._1.mediaType to booksApi.get.outputs._1.bodies._1.format.encode(response.body)
                    else -> ktorNotAcceptable(accept, "Books.get")
                }
            call.respondTapik(200, headers, encodedBody)
        }
        is GetResponse.NotFound -> {
            val headers = emptyMap<String, List<String>>()
            val encodedBody: Pair<MediaType, ByteArray>? = null
            call.respondTapik(404, headers, encodedBody)
        }
    }
}

private suspend fun handleCreate(
    handler: BooksServer,
    call: RoutingCall
) = handleTapikCall(call) {
    val booksApi: Books = handler.booksApi
    val xRequestIdRaw = requireKtorInput(call.request.headers["X-Request-Id"], "Books.create", "header", "X-Request-Id")
    val accept = ktorAccept(call.request.headers)
    val xRequestId = decodeRequest(booksApi.create.headers._1.format, xRequestIdRaw, "Books.create header X-Request-Id")
    val contentType = ktorContentType(call.request.headers, "Books.create")
    val body =
        when {
            matchesRequestMediaType(contentType, booksApi.create.input.bodies._1.mediaType) ->
                decodeRequest(booksApi.create.input.bodies._1.format, call.receiveTapikBody(), "Books.create body")
            else -> ktorUnsupportedMediaType(contentType, "Books.create")
        }
    val response =
        handler.create(
            xRequestId = xRequestId,
            body = body
        )

    when (response) {
        is CreateResponse.Created -> {
            val headers = buildMap {
                put("Location", listOf(booksApi.create.outputs._1.headers._1.format.encode(response.location)))
            }
            val encodedBody =
                when (selectResponseMediaType(accept, listOf(booksApi.create.outputs._1.bodies._1.mediaType))) {
                    booksApi.create.outputs._1.bodies._1.mediaType -> booksApi.create.outputs._1.bodies._1.mediaType to booksApi.create.outputs._1.bodies._1.format.encode(response.body)
                    else -> ktorNotAcceptable(accept, "Books.create")
                }
            call.respondTapik(201, headers, encodedBody)
        }
        is CreateResponse.BadRequest -> {
            val headers = emptyMap<String, List<String>>()
            val encodedBody: Pair<MediaType, ByteArray>? = null
            call.respondTapik(400, headers, encodedBody)
        }
    }
}