package dev.akif.tapik.target.ktor.client

import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.target.ktor.server.KtorServerTarget
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.server.routing.Route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication

/** Calls generated Ktor server routes through a generated Ktor client built from the same API. */
class KtorClientServerConformanceSpec :
    FunSpec({
        val request = GenerationRequest(apis = listOf(Books))
        val books =
            GeneratedBooksClient(
                KtorClientTarget.generate(request).artifacts + KtorServerTarget.generate(request).artifacts,
                BOOKS_HANDLER
            )
        val install =
            books.classLoader
                .loadClass("ktor.client.fixture.BooksHandlerFixture")
                .getMethod("install", Route::class.java)

        fun conformance(test: suspend (io.ktor.client.HttpClient) -> Unit) =
            testApplication {
                routing { install.invoke(null, this) }
                test(client)
            }

        test("exchange defaulted and repeated queries and a successful response") {
            conformance { client ->
                books.call("list", client).toString() shouldBe
                    "Ok(body=[Book(id=BookId(value=page-1), title=, authors=[])])"
                books.call("listPage", client, "2", "a,b|c").toString() shouldBe
                    "Ok(body=[Book(id=BookId(value=page-2), title=a,b|c, authors=[])])"
            }
        }

        test("exchange path values and a declared bodyless error") {
            conformance { client ->
                books.call("get", client, "b 1").toString() shouldBe
                    "Ok(body=Book(id=BookId(value=b 1), title=Title, authors=[]))"
                books.call("get", client, "missing").toString() shouldBe "NotFound"
            }
        }

        test("exchange a request body, a response header, and a declared error") {
            conformance { client ->
                books.call("create", client, "Dune").toString() shouldBe
                    "Created(body=Book(id=BookId(value=new), title=Dune, authors=[]), location=/books/new)"
                books.call("create", client, "").toString() shouldBe "BadRequest"
            }
        }
    })

private val BOOKS_HANDLER: String =
    """
    @file:JvmName("BooksHandlerFixture")

    package ktor.client.fixture

    import dev.akif.tapik.generated.test.fixtures.library.Books.BooksServer
    import dev.akif.tapik.generated.test.fixtures.library.Books.CreateResponse
    import dev.akif.tapik.generated.test.fixtures.library.Books.GetResponse
    import dev.akif.tapik.generated.test.fixtures.library.Books.ListResponse
    import dev.akif.tapik.generated.test.fixtures.library.Books.booksRoutes
    import dev.akif.tapik.test.fixtures.library.AuthorId
    import dev.akif.tapik.test.fixtures.library.Book
    import dev.akif.tapik.test.fixtures.library.BookId
    import dev.akif.tapik.test.fixtures.library.Books
    import dev.akif.tapik.test.fixtures.library.CreateBook
    import io.ktor.server.routing.Route
    import java.util.UUID

    class BooksHandler : BooksServer {
        override val booksApi: Books = Books

        override suspend fun list(xRequestId: UUID, page: Int, authorId: List<AuthorId>?): ListResponse =
            ListResponse.Ok(
                listOf(Book(BookId("page-${'$'}page"), authorId.orEmpty().joinToString("|") { it.value }, emptyList()))
            )

        override suspend fun get(bookId: BookId, xRequestId: UUID): GetResponse =
            if (bookId.value == "missing") GetResponse.NotFound else GetResponse.Ok(Book(bookId, "Title", emptyList()))

        override suspend fun create(xRequestId: UUID, body: CreateBook): CreateResponse =
            if (body.title.isBlank()) {
                CreateResponse.BadRequest
            } else {
                CreateResponse.Created(Book(BookId("new"), body.title, emptyList()), "/books/new")
            }
    }

    fun install(route: Route) {
        route.booksRoutes(BooksHandler())
    }
    """.trimIndent()
