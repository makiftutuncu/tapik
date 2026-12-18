package dev.akif.tapik.generated.books

import dev.akif.tapik.target.java.httpclient.JavaHttpClientTransport
import dev.akif.tapik.target.java.httpclient.decodeRequiredResponseHeader
import dev.akif.tapik.target.java.httpclient.decodeResponseBody
import dev.akif.tapik.target.java.httpclient.selectResponseBodyMediaType
import dev.akif.tapik.target.java.httpclient.unexpectedStatus
import dev.akif.tapik.test.fixtures.library.AuthorId
import dev.akif.tapik.test.fixtures.library.BookId
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.CreateBook
import java.util.UUID

public interface BooksClient {
    public val booksApi: Books

    public val javaHttpClientTransport: JavaHttpClientTransport

    /** List books */
    public fun list(
        xRequestId: UUID,
        page: Int = booksApi.list.uri.queries._1.presence.value,
        authorId: List<AuthorId>? = null
    ): ListResponse {
        val endpoint = booksApi.list
        val response =
            this.javaHttpClientTransport.exchange(
                method = endpoint.method,
                uri = endpoint.uri,
                queryValues =
                    buildMap {
                        put("page", listOf(booksApi.list.uri.queries._1.format.encode(page)))
                        authorId?.let { value -> put("authorId", booksApi.list.uri.queries._2.format.encode(value)) }
                    },
                headers =
                    buildMap {
                        put("X-Request-Id", listOf(booksApi.list.headers._1.format.encode(xRequestId)))
                    }
            )

        return when {
            booksApi.list.outputs._1.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = listOf(booksApi.list.outputs._1.bodies._1.mediaType), allowsNoBody = false, endpointId = "Books.list")
                val decodedBody = decodeResponseBody(booksApi.list.outputs._1.bodies._1.format, response, "Books.list")
                ListResponse.Ok(decodedBody)
            }
            else -> unexpectedStatus(response, "Books.list")
        }
    }

    /** Get a book */
    public fun get(
        bookId: BookId,
        xRequestId: UUID
    ): GetResponse {
        val endpoint = booksApi.get
        val response =
            this.javaHttpClientTransport.exchange(
                method = endpoint.method,
                uri = endpoint.uri,
                pathValues =
                    mapOf(
                        "bookId" to booksApi.get.uri.paths._1.format.encode(bookId)
                    ),
                headers =
                    buildMap {
                        put("X-Request-Id", listOf(booksApi.get.headers._1.format.encode(xRequestId)))
                    }
            )

        return when {
            booksApi.get.outputs._1.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = listOf(booksApi.get.outputs._1.bodies._1.mediaType), allowsNoBody = false, endpointId = "Books.get")
                val decodedBody = decodeResponseBody(booksApi.get.outputs._1.bodies._1.format, response, "Books.get")
                GetResponse.Ok(decodedBody)
            }
            booksApi.get.outputs._2.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = emptyList(), allowsNoBody = true, endpointId = "Books.get")
                GetResponse.NotFound
            }
            else -> unexpectedStatus(response, "Books.get")
        }
    }

    /** Create a book */
    public fun create(
        xRequestId: UUID,
        body: CreateBook
    ): CreateResponse {
        val endpoint = booksApi.create
        val response =
            this.javaHttpClientTransport.exchange(
                method = endpoint.method,
                uri = endpoint.uri,
                headers =
                    buildMap {
                        put("X-Request-Id", listOf(booksApi.create.headers._1.format.encode(xRequestId)))
                    },
                body = booksApi.create.input.bodies._1.mediaType to booksApi.create.input.bodies._1.format.encode(body)
            )

        return when {
            booksApi.create.outputs._1.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = listOf(booksApi.create.outputs._1.bodies._1.mediaType), allowsNoBody = false, endpointId = "Books.create")
                val decodedBody = decodeResponseBody(booksApi.create.outputs._1.bodies._1.format, response, "Books.create")
                val location = decodeRequiredResponseHeader(booksApi.create.outputs._1.headers._1.format, response, "Location", "Books.create")
                CreateResponse.Created(decodedBody, location)
            }
            booksApi.create.outputs._2.matcher.matches(response.status) -> {
                selectResponseBodyMediaType(response = response, offered = emptyList(), allowsNoBody = true, endpointId = "Books.create")
                CreateResponse.BadRequest
            }
            else -> unexpectedStatus(response, "Books.create")
        }
    }
}
