package dev.akif.tapik.generated.books

import dev.akif.tapik.target.spring.webclient.WebClientRequestBody
import dev.akif.tapik.target.spring.webclient.WebClientTransport
import dev.akif.tapik.target.spring.webclient.decodeResponseBody
import dev.akif.tapik.target.spring.webclient.decodeResponseHeader
import dev.akif.tapik.target.spring.webclient.selectResponseBodyMediaType
import dev.akif.tapik.target.spring.webclient.webClientUri
import dev.akif.tapik.test.fixtures.library.AuthorId
import dev.akif.tapik.test.fixtures.library.BookId
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.CreateBook
import java.util.UUID
import kotlinx.coroutines.reactor.awaitSingle

public interface BooksClient {
    public val booksApi: Books

    public val webClientTransport: WebClientTransport

    /** List books */
    public suspend fun list(
        xRequestId: UUID,
        page: Int = booksApi.list.uri.queries._1.presence.value,
        authorId: List<AuthorId>? = null
    ): ListResponse {
        val endpoint = booksApi.list
        val response =
            this.webClientTransport.exchange(
                method = endpoint.method,
                uri = { uriBuilder ->
                    webClientUri(
                        builder = uriBuilder,
                        uri = endpoint.uri,
                        queryValues = buildMap {
                            put("page", listOf(booksApi.list.uri.queries._1.format.encode(page)))
                            authorId?.let { value -> put("authorId", booksApi.list.uri.queries._2.format.encode(value)) }
                        }
                    )
                },
                headers = buildMap {
                    put("X-Request-Id", listOf(booksApi.list.headers._1.format.encode(xRequestId)))
                },
                body = null
            ).awaitSingle()

        return when {
            booksApi.list.outputs._1.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = listOf(booksApi.list.outputs._1.bodies._1.mediaType), allowsNoBody = false, endpointId = "Books.list")
                val decodedBody = decodeResponseBody(booksApi.list.outputs._1.bodies._1.format, response.body, "Books.list")
                ListResponse.Ok(decodedBody)
            }
            else -> error("Unexpected status " + response.status.code + " for Books.list")
        }
    }

    /** Get a book */
    public suspend fun get(
        bookId: BookId,
        xRequestId: UUID
    ): GetResponse {
        val endpoint = booksApi.get
        val response =
            this.webClientTransport.exchange(
                method = endpoint.method,
                uri = { uriBuilder ->
                    webClientUri(
                        builder = uriBuilder,
                        uri = endpoint.uri,
                        pathValues = mapOf(
                            "bookId" to booksApi.get.uri.paths._1.format.encode(bookId)
                        )
                    )
                },
                headers = buildMap {
                    put("X-Request-Id", listOf(booksApi.get.headers._1.format.encode(xRequestId)))
                },
                body = null
            ).awaitSingle()

        return when {
            booksApi.get.outputs._1.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = listOf(booksApi.get.outputs._1.bodies._1.mediaType), allowsNoBody = false, endpointId = "Books.get")
                val decodedBody = decodeResponseBody(booksApi.get.outputs._1.bodies._1.format, response.body, "Books.get")
                GetResponse.Ok(decodedBody)
            }
            booksApi.get.outputs._2.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = emptyList(), allowsNoBody = true, endpointId = "Books.get")
                GetResponse.NotFound
            }
            else -> error("Unexpected status " + response.status.code + " for Books.get")
        }
    }

    /** Create a book */
    public suspend fun create(
        xRequestId: UUID,
        body: CreateBook
    ): CreateResponse {
        val endpoint = booksApi.create
        val response =
            this.webClientTransport.exchange(
                method = endpoint.method,
                uri = { uriBuilder ->
                    webClientUri(
                        builder = uriBuilder,
                        uri = endpoint.uri
                    )
                },
                headers = buildMap {
                    put("X-Request-Id", listOf(booksApi.create.headers._1.format.encode(xRequestId)))
                },
                body = WebClientRequestBody(booksApi.create.input.bodies._1.mediaType, booksApi.create.input.bodies._1.format.encode(body))
            ).awaitSingle()

        return when {
            booksApi.create.outputs._1.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = listOf(booksApi.create.outputs._1.bodies._1.mediaType), allowsNoBody = false, endpointId = "Books.create")
                val decodedBody = decodeResponseBody(booksApi.create.outputs._1.bodies._1.format, response.body, "Books.create")
                val location = decodeResponseHeader(booksApi.create.outputs._1.headers._1.format, response.headers.entries.firstOrNull { (name, _) -> name.equals("Location", ignoreCase = true) }?.value?.firstOrNull() ?: error("Missing response header Location for Books.create"), "Books.create")
                CreateResponse.Created(decodedBody, location)
            }
            booksApi.create.outputs._2.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = emptyList(), allowsNoBody = true, endpointId = "Books.create")
                CreateResponse.BadRequest
            }
            else -> error("Unexpected status " + response.status.code + " for Books.create")
        }
    }
}
