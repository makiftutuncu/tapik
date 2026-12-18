package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.targetConfigurationOf
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jetbrains.kotlin.cli.common.ExitCode
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient
import java.net.URLClassLoader

/** Serves generated Books adapters in both modes through Spring WebFlux's `WebTestClient`. */
class WebFluxRuntimeSpec :
    FunSpec({
        val servers = listOf(GeneratedBooksServer(coroutines = true), GeneratedBooksServer(coroutines = false))

        test("decode defaulted queries and required headers, and encode a successful response") {
            servers.forEach { server ->
                withClue(server.mode) {
                    server.client
                        .get()
                        .uri("/books")
                        .header("X-Request-Id", REQUEST_ID)
                        .exchange()
                        .expectStatus()
                        .isOk
                        .expectHeader()
                        .contentType(MediaType.APPLICATION_JSON)
                        .expectHeader()
                        .valueEquals("Vary", "Accept")
                        .expectBody(String::class.java)
                        .isEqualTo("""[{"id":"page-1:none","title":"$REQUEST_ID","authors":[]}]""")
                }
            }
        }

        test("preserve repeated query occurrences and explicit values") {
            servers.forEach { server ->
                withClue(server.mode) {
                    server.client
                        .get()
                        .uri("/books?page=2&authorId=a,b&authorId=c")
                        .header("X-Request-Id", REQUEST_ID)
                        .exchange()
                        .expectStatus()
                        .isOk
                        .expectBody(String::class.java)
                        .isEqualTo("""[{"id":"page-2:a,b|c","title":"$REQUEST_ID","authors":[]}]""")
                }
            }
        }

        test("reject malformed and missing request values as bad requests") {
            servers.forEach { server ->
                withClue(server.mode) {
                    server.client
                        .get()
                        .uri("/books?page=x")
                        .header("X-Request-Id", REQUEST_ID)
                        .exchange()
                        .expectStatus()
                        .isBadRequest
                    server.client
                        .get()
                        .uri("/books")
                        .exchange()
                        .expectStatus()
                        .isBadRequest
                    server.client
                        .post()
                        .uri("/books")
                        .header("X-Request-Id", REQUEST_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue("{not json")
                        .exchange()
                        .expectStatus()
                        .isBadRequest
                }
            }
        }

        test("decode a path value and encode a declared bodyless error") {
            servers.forEach { server ->
                withClue(server.mode) {
                    server.client
                        .get()
                        .uri("/books/{bookId}", "a b")
                        .header("X-Request-Id", REQUEST_ID)
                        .exchange()
                        .expectStatus()
                        .isOk
                        .expectBody(String::class.java)
                        .isEqualTo("""{"id":"a b","title":"Dune","authors":[]}""")
                    server.client
                        .get()
                        .uri("/books/missing")
                        .header("X-Request-Id", REQUEST_ID)
                        .exchange()
                        .expectStatus()
                        .isNotFound
                        .expectHeader()
                        .doesNotExist("Content-Type")
                        .expectBody()
                        .isEmpty
                }
            }
        }

        test("negotiate the response body and reject unacceptable media types") {
            servers.forEach { server ->
                withClue(server.mode) {
                    server.client
                        .get()
                        .uri("/books/a")
                        .header("X-Request-Id", REQUEST_ID)
                        .accept(MediaType.TEXT_PLAIN)
                        .exchange()
                        .expectStatus()
                        .isEqualTo(HttpStatus.NOT_ACCEPTABLE)
                }
            }
        }

        test("decode a request body, encode a response header, and reject unsupported media types") {
            servers.forEach { server ->
                withClue(server.mode) {
                    server.client
                        .post()
                        .uri("/books")
                        .header("X-Request-Id", REQUEST_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue("""{"title":"Dune","authorIds":["a"]}""")
                        .exchange()
                        .expectStatus()
                        .isCreated
                        .expectHeader()
                        .valueEquals("Location", "/books/new")
                        .expectBody(String::class.java)
                        .isEqualTo("""{"id":"new","title":"Dune","authors":[]}""")
                    server.client
                        .post()
                        .uri("/books")
                        .header("X-Request-Id", REQUEST_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue("""{"title":"","authorIds":[]}""")
                        .exchange()
                        .expectStatus()
                        .isBadRequest
                        .expectBody()
                        .isEmpty
                    server.client
                        .post()
                        .uri("/books")
                        .header("X-Request-Id", REQUEST_ID)
                        .contentType(MediaType.TEXT_PLAIN)
                        .bodyValue("Dune")
                        .exchange()
                        .expectStatus()
                        .isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                }
            }
        }
    })

private class GeneratedBooksServer(
    coroutines: Boolean
) {
    val mode: String = if (coroutines) "suspending" else "reactive"
    val client: WebTestClient

    init {
        val packageName = "webflux.$mode"
        val sources =
            WebFluxTarget
                .generate(
                    GenerationRequest(
                        listOf(Books),
                        targetConfigurationOf("packageName" to packageName, "coroutines" to coroutines.toString())
                    )
                ).artifacts
                .filter { artifact -> artifact.kind == ArtifactKind.SOURCE }
                .map { artifact -> artifact.content }
        val compilation = compileKotlin(*(sources + handlerSource(packageName, coroutines)).toTypedArray())
        withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
        val loader =
            URLClassLoader(
                arrayOf(compilation.outputDirectory.toUri().toURL()),
                GeneratedBooksServer::class.java.classLoader
            )
        val handler =
            loader
                .loadClass("$packageName.handlers.BooksHandler")
                .getDeclaredConstructor()
                .newInstance()
        val controller =
            loader
                .loadClass("$packageName.books.BooksGeneratedController")
                .declaredConstructors
                .single()
                .apply { isAccessible = true }
                .newInstance(handler)
        client = WebTestClient.bindToController(controller).build()
    }
}

private fun handlerSource(
    packageName: String,
    coroutines: Boolean
): String {
    val function = if (coroutines) "suspend fun" else "fun"
    val wrap: (String) -> String = { value -> if (coroutines) value else "Mono.just($value)" }
    val type: (String) -> String = { value -> if (coroutines) value else "Mono<$value>" }
    val listType = type("ListResponse")
    val getType = type("GetResponse")
    val createType = type("CreateResponse")
    val listBody =
        wrap("ListResponse.Ok(listOf(Book(BookId(\"page-\$page:\$authors\"), xRequestId.toString(), emptyList())))")
    val getBody =
        wrap(
            "if (bookId.value == \"missing\") GetResponse.NotFound else GetResponse.Ok(Book(bookId, \"Dune\", emptyList()))"
        )
    val createBody =
        wrap(
            "if (body.title.isBlank()) CreateResponse.BadRequest " +
                "else CreateResponse.Created(Book(BookId(\"new\"), body.title, emptyList()), \"/books/new\")"
        )
    return """
        package $packageName.handlers

        import $packageName.books.BooksServer
        import $packageName.books.CreateResponse
        import $packageName.books.GetResponse
        import $packageName.books.ListResponse
        import dev.akif.tapik.test.fixtures.library.AuthorId
        import dev.akif.tapik.test.fixtures.library.Book
        import dev.akif.tapik.test.fixtures.library.BookId
        import dev.akif.tapik.test.fixtures.library.Books
        import dev.akif.tapik.test.fixtures.library.CreateBook
        import java.util.UUID
        import reactor.core.publisher.Mono

        class BooksHandler : BooksServer {
            override val booksApi: Books = Books

            override $function list(xRequestId: UUID, page: Int, authorId: List<AuthorId>?): $listType {
                val authors = authorId?.joinToString("|") { id -> id.value } ?: "none"
                return $listBody
            }

            override $function get(bookId: BookId, xRequestId: UUID): $getType =
                $getBody

            override $function create(xRequestId: UUID, body: CreateBook): $createType =
                $createBody
        }
        """.trimIndent()
}

private const val REQUEST_ID: String = "5f0c8a3e-4d5b-4a8e-9a8c-2a4f9d6c1b7e"
