package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.routing.Route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.jetbrains.kotlin.cli.common.ExitCode
import java.lang.reflect.Method
import java.net.URLClassLoader

/** Serves generated Books routes through Ktor's test engine. */
class KtorServerRuntimeSpec :
    FunSpec({
        val install = compileBooksRoutes()

        fun books(test: suspend ApplicationTestBuilder.() -> Unit) =
            testApplication {
                routing { install.invoke(null, this) }
                test()
            }

        test("serve a successful typed request and response") {
            books {
                val response = client.get("/books/b1") { header("X-Request-Id", REQUEST_ID) }

                response.status shouldBe HttpStatusCode.OK
                response.contentType()?.withoutParameters() shouldBe ContentType.Application.Json
                response.bodyAsText() shouldBe """{"id":"b1","title":"Title","authors":[]}"""
            }
        }

        test("serve a declared bodyless error") {
            books {
                val response = client.get("/books/missing") { header("X-Request-Id", REQUEST_ID) }

                response.status shouldBe HttpStatusCode.NotFound
                response.bodyAsText() shouldBe ""
            }
        }

        test("decode defaulted and repeated queries from raw occurrences") {
            books {
                client.get("/books") { header("X-Request-Id", REQUEST_ID) }.bodyAsText() shouldContain
                    """"id":"page-1","title":"""""
                client
                    .get("/books?page=2&authorId=a,b&authorId=c") { header("X-Request-Id", REQUEST_ID) }
                    .bodyAsText() shouldContain """"id":"page-2","title":"a,b|c""""
            }
        }

        test("reject invalid and missing inputs as bad requests") {
            books {
                client.get("/books/b1") { header("X-Request-Id", "not-a-uuid") }.shouldBeBadRequest(
                    "Cannot decode Books.get header X-Request-Id"
                )
                client.get("/books/b1").shouldBeBadRequest("Books.get header X-Request-Id is required")
                client.get("/books?page=abc") { header("X-Request-Id", REQUEST_ID) }.shouldBeBadRequest(
                    "Cannot decode Books.list query page"
                )
                client
                    .post("/books") {
                        header("X-Request-Id", REQUEST_ID)
                        contentType(ContentType.Application.Json)
                        setBody("{not json")
                    }.shouldBeBadRequest("Cannot decode Books.create body")
            }
        }

        test("encode a created response with its required header") {
            books {
                val response =
                    client.post("/books") {
                        header("X-Request-Id", REQUEST_ID)
                        contentType(ContentType.Application.Json)
                        setBody("""{"title":"Dune","authorIds":[]}""")
                    }

                response.status shouldBe HttpStatusCode.Created
                response.headers[HttpHeaders.Location] shouldBe "/books/new"
                response.bodyAsText() shouldBe """{"id":"new","title":"Dune","authors":[]}"""
            }
        }

        test("serve a declared error chosen by the handler") {
            books {
                val response =
                    client.post("/books") {
                        header("X-Request-Id", REQUEST_ID)
                        contentType(ContentType.Application.Json)
                        setBody("""{"title":"","authorIds":[]}""")
                    }

                response.status shouldBe HttpStatusCode.BadRequest
                response.bodyAsText() shouldBe ""
            }
        }

        test("reject unsupported request media and unacceptable responses") {
            books {
                val unsupported =
                    client.post("/books") {
                        header("X-Request-Id", REQUEST_ID)
                        contentType(ContentType.Text.Plain)
                        setBody("Dune")
                    }
                unsupported.status shouldBe HttpStatusCode.UnsupportedMediaType
                unsupported.bodyAsText() shouldBe "Unsupported Content-Type text/plain; charset=UTF-8 for Books.create"

                val unacceptable =
                    client.get("/books/b1") {
                        header("X-Request-Id", REQUEST_ID)
                        header(HttpHeaders.Accept, "application/xml")
                    }
                unacceptable.status shouldBe HttpStatusCode.NotAcceptable
                unacceptable.bodyAsText() shouldBe "No response body matches Accept application/xml for Books.get"
            }
        }
    })

private suspend fun HttpResponse.shouldBeBadRequest(message: String) {
    status shouldBe HttpStatusCode.BadRequest
    contentType()?.withoutParameters() shouldBe ContentType.Text.Plain
    bodyAsText() shouldContain message
}

private fun compileBooksRoutes(): Method {
    val generated = KtorServerTarget.generate(GenerationRequest(apis = listOf(Books))).artifacts.map { it.content }
    val compilation = compileKotlin(*(generated + BOOKS_HANDLER).toTypedArray())
    withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
    val loader =
        URLClassLoader(
            arrayOf(compilation.outputDirectory.toUri().toURL()),
            KtorServerRuntimeSpec::class.java.classLoader
        )
    return loader.loadClass("ktor.fixture.BooksFixture").getMethod("install", Route::class.java)
}

private const val REQUEST_ID: String = "5f0c8a3e-4d5b-4a8e-9a8c-2a4f9d6c1b7e"

private val BOOKS_HANDLER: String =
    """
    @file:JvmName("BooksFixture")

    package ktor.fixture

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
