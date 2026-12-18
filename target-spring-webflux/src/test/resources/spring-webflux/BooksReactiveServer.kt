package dev.akif.tapik.generated.books

import dev.akif.tapik.MediaType
import dev.akif.tapik.common.server.matchesRequestMediaType
import dev.akif.tapik.common.server.selectResponseMediaType
import dev.akif.tapik.target.spring.webflux.decodeRequest
import dev.akif.tapik.target.spring.webflux.webFluxNotAcceptable
import dev.akif.tapik.target.spring.webflux.webFluxResponse
import dev.akif.tapik.target.spring.webflux.webFluxUnsupportedMediaType
import dev.akif.tapik.test.fixtures.library.AuthorId
import dev.akif.tapik.test.fixtures.library.BookId
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.CreateBook
import java.util.UUID
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity
import org.springframework.util.MultiValueMap
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import reactor.core.publisher.Mono

public interface BooksServer {
    public val booksApi: Books
        get() = Books

    /** List books */
    public fun list(
        xRequestId: UUID,
        page: Int = booksApi.list.uri.queries._1.presence.value,
        authorId: List<AuthorId>? = null
    ): Mono<ListResponse>

    /** Get a book */
    public fun get(
        bookId: BookId,
        xRequestId: UUID
    ): Mono<GetResponse>

    /** Create a book */
    public fun create(
        xRequestId: UUID,
        body: CreateBook
    ): Mono<CreateResponse>
}

@RestController
internal class BooksGeneratedController(
    private val handler: BooksServer
) {
    private val booksApi: Books
        get() = handler.booksApi

    @GetMapping(path = ["/books"], produces = ["application/json"])
    public fun list(
        @RequestHeader(name = "X-Request-Id", required = true) xRequestIdRaw: String,
        @RequestParam(name = "page", required = false) pageRaw: String? = null,
        @RequestParam queryParameters: MultiValueMap<String, String>,
        @RequestHeader(name = HttpHeaders.ACCEPT, required = false) accept: String? = null
    ): Mono<ResponseEntity<ByteArray>> {
        val authorIdRaw = queryParameters["authorId"]
        val page = pageRaw?.let { raw -> decodeRequest(booksApi.list.uri.queries._1.format, raw, "Books.list query page") } ?: booksApi.list.uri.queries._1.presence.value
        val authorId = authorIdRaw?.let { raw -> decodeRequest(booksApi.list.uri.queries._2.format, raw, "Books.list query authorId") }
        val xRequestId = decodeRequest(booksApi.list.headers._1.format, xRequestIdRaw, "Books.list header X-Request-Id")
        return this.handler.list(
            xRequestId = xRequestId,
            page = page,
            authorId = authorId
        ).map { response ->
            when (response) {
                is ListResponse.Ok -> {
                    val headers = emptyMap<String, List<String>>()
                    val encodedBody =
                        when (selectResponseMediaType(accept, listOf(booksApi.list.outputs._1.bodies._1.mediaType))) {
                            booksApi.list.outputs._1.bodies._1.mediaType -> booksApi.list.outputs._1.bodies._1.mediaType to booksApi.list.outputs._1.bodies._1.format.encode(response.body)
                            else -> webFluxNotAcceptable(accept, "Books.list")
                        }
                    webFluxResponse(200, headers, encodedBody)
                }
            }
        }
    }

    @GetMapping(path = ["/books/{bookId}"])
    public fun get(
        @PathVariable(name = "bookId") bookIdRaw: String,
        @RequestHeader(name = "X-Request-Id", required = true) xRequestIdRaw: String,
        @RequestHeader(name = HttpHeaders.ACCEPT, required = false) accept: String? = null
    ): Mono<ResponseEntity<ByteArray>> {
        val bookId = decodeRequest(booksApi.get.uri.paths._1.format, bookIdRaw, "Books.get path bookId")
        val xRequestId = decodeRequest(booksApi.get.headers._1.format, xRequestIdRaw, "Books.get header X-Request-Id")
        return this.handler.get(
            bookId = bookId,
            xRequestId = xRequestId
        ).map { response ->
            when (response) {
                is GetResponse.Ok -> {
                    val headers = emptyMap<String, List<String>>()
                    val encodedBody =
                        when (selectResponseMediaType(accept, listOf(booksApi.get.outputs._1.bodies._1.mediaType))) {
                            booksApi.get.outputs._1.bodies._1.mediaType -> booksApi.get.outputs._1.bodies._1.mediaType to booksApi.get.outputs._1.bodies._1.format.encode(response.body)
                            else -> webFluxNotAcceptable(accept, "Books.get")
                        }
                    webFluxResponse(200, headers, encodedBody)
                }
                is GetResponse.NotFound -> {
                    val headers = emptyMap<String, List<String>>()
                    val encodedBody: Pair<MediaType, ByteArray>? = null
                    webFluxResponse(404, headers, encodedBody)
                }
            }
        }
    }

    @PostMapping(path = ["/books"], consumes = ["application/json"])
    public fun create(
        @RequestHeader(name = "X-Request-Id", required = true) xRequestIdRaw: String,
        @RequestBody(required = true) bodyBytes: ByteArray,
        @RequestHeader(name = HttpHeaders.CONTENT_TYPE, required = true) contentType: String,
        @RequestHeader(name = HttpHeaders.ACCEPT, required = false) accept: String? = null
    ): Mono<ResponseEntity<ByteArray>> {
        val xRequestId = decodeRequest(booksApi.create.headers._1.format, xRequestIdRaw, "Books.create header X-Request-Id")
        val body =
            when {
                matchesRequestMediaType(contentType, booksApi.create.input.bodies._1.mediaType) -> decodeRequest(booksApi.create.input.bodies._1.format, bodyBytes, "Books.create body")
                else -> webFluxUnsupportedMediaType(contentType, "Books.create")
            }
        return this.handler.create(
            xRequestId = xRequestId,
            body = body
        ).map { response ->
            when (response) {
                is CreateResponse.Created -> {
                    val headers = buildMap {
                        put("Location", listOf(booksApi.create.outputs._1.headers._1.format.encode(response.location)))
                    }
                    val encodedBody =
                        when (selectResponseMediaType(accept, listOf(booksApi.create.outputs._1.bodies._1.mediaType))) {
                            booksApi.create.outputs._1.bodies._1.mediaType -> booksApi.create.outputs._1.bodies._1.mediaType to booksApi.create.outputs._1.bodies._1.format.encode(response.body)
                            else -> webFluxNotAcceptable(accept, "Books.create")
                        }
                    webFluxResponse(201, headers, encodedBody)
                }
                is CreateResponse.BadRequest -> {
                    val headers = emptyMap<String, List<String>>()
                    val encodedBody: Pair<MediaType, ByteArray>? = null
                    webFluxResponse(400, headers, encodedBody)
                }
            }
        }
    }
}
