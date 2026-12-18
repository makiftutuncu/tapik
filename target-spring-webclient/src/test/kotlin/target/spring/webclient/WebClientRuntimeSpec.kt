package dev.akif.tapik.target.spring.webclient

import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.targetConfigurationOf
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jetbrains.kotlin.cli.common.ExitCode
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.mock.http.client.reactive.MockClientHttpRequest
import org.springframework.web.reactive.function.client.ClientRequest
import org.springframework.web.reactive.function.client.ClientResponse
import org.springframework.web.reactive.function.client.ExchangeFunction
import org.springframework.web.reactive.function.client.ExchangeStrategies
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono
import java.lang.reflect.InvocationTargetException
import java.net.URI
import java.net.URLClassLoader

/** Calls generated Books clients in both modes through a stubbed WebClient exchange function. */
class WebClientRuntimeSpec :
    FunSpec({
        val books = GeneratedBooksClients()

        listOf(true, false).forEach { coroutines ->
            val mode = if (coroutines) "suspending" else "reactive"

            test("$mode: send defaulted queries and required headers, and decode a successful response") {
                val exchanges = Exchanges { json(HttpStatus.OK, """[{"id":"b1","title":"Dune","authors":[]}]""") }

                books.call("list", exchanges.client(), coroutines).toString() shouldBe
                    "Ok(body=[Book(id=BookId(value=b1), title=Dune, authors=[])])"
                val request = exchanges.requests.single()
                request.method shouldBe HttpMethod.GET
                request.uri.toString() shouldBe "https://library.example/api/books?page=1"
                request.headers["X-Request-Id"] shouldBe listOf(REQUEST_ID)
            }

            test("$mode: encode path and repeated query values once below the base URL") {
                val exchanges = Exchanges { json(HttpStatus.OK, "[]") }
                books.call("listPage", exchanges.client(), coroutines, "2", "a|b c,d")
                exchanges.requests
                    .single()
                    .uri
                    .toString() shouldBe
                    "https://library.example/api/books?page=2&authorId=a&authorId=b%20c%2Cd"

                val get = Exchanges { json(HttpStatus.OK, """{"id":"a b/c","title":"Dune","authors":[]}""") }
                books.call("get", get.client(), coroutines, "a b/c").toString() shouldBe
                    "Ok(body=Book(id=BookId(value=a b/c), title=Dune, authors=[]))"
                get.requests
                    .single()
                    .uri
                    .toString() shouldBe "https://library.example/api/books/a%20b%2Fc"
            }

            test("$mode: send an encoded request body and decode a created response with its header") {
                val exchanges =
                    Exchanges {
                        ClientResponse
                            .create(HttpStatus.CREATED)
                            .header("Content-Type", "application/json; charset=UTF-8")
                            .header("Location", "/books/new")
                            .body("""{"id":"new","title":"Dune","authors":[]}""")
                            .build()
                    }

                books.call("create", exchanges.client(), coroutines, "Dune").toString() shouldBe
                    "Created(body=Book(id=BookId(value=new), title=Dune, authors=[]), location=/books/new)"
                val request = exchanges.requests.single()
                request.method shouldBe HttpMethod.POST
                request.headers["Content-Type"] shouldBe listOf("application/json")
                request.body shouldBe """{"title":"Dune","authorIds":[]}"""
            }

            test("$mode: decode declared bodyless error responses") {
                books
                    .call(
                        "get",
                        Exchanges { empty(HttpStatus.NOT_FOUND) }.client(),
                        coroutines,
                        "x"
                    ).toString() shouldBe
                    "NotFound"
                books
                    .call("create", Exchanges { empty(HttpStatus.BAD_REQUEST) }.client(), coroutines, "")
                    .toString() shouldBe "BadRequest"
            }

            test("$mode: reject undeclared and non-conforming responses") {
                listOf(
                    Exchanges { empty(HttpStatus.INTERNAL_SERVER_ERROR) } to "Unexpected status 500 for Books.create",
                    Exchanges { json(HttpStatus.CREATED, """{"id":"new","title":"Dune","authors":[]}""") } to
                        "Missing response header Location for Books.create",
                    Exchanges {
                        ClientResponse
                            .create(HttpStatus.CREATED)
                            .header("Content-Type", "text/plain")
                            .header("Location", "/books/new")
                            .body("Dune")
                            .build()
                    } to "Unexpected response media type text/plain for Books.create"
                ).forEach { (exchanges, message) ->
                    shouldThrow<IllegalStateException> {
                        books.call("create", exchanges.client(), coroutines, "Dune")
                    }.message shouldContain message
                }
            }
        }

        test("reactive: send nothing until subscribed and send again for every subscription") {
            val exchanges = Exchanges { empty(HttpStatus.NOT_FOUND) }
            val result = books.lazyGet(exchanges.client()) as Mono<*>

            exchanges.requests.shouldBeEmpty()
            result.block().toString() shouldBe "NotFound"
            result.block().toString() shouldBe "NotFound"
            exchanges.requests shouldHaveSize 2
        }

        test("transport emits empty bytes for an empty body and snapshots the response") {
            val exchanges = Exchanges { empty(HttpStatus.NO_CONTENT) }
            val response =
                WebClientTransport(exchanges.client())
                    .exchange(
                        method = dev.akif.tapik.Method.DELETE,
                        uri = { builder -> builder.path("/books/1").build() }
                    ).block()!!

            response.status shouldBe dev.akif.tapik.Status.NoContent
            response.mediaType shouldBe null
            response.body.size shouldBe 0
            exchanges.requests
                .single()
                .uri
                .toString() shouldBe "https://library.example/api/books/1"
        }
    })

private class GeneratedBooksClients {
    private val fixture: Class<*>

    init {
        val suspending =
            WebClientTarget.generate(
                GenerationRequest(listOf(Books), targetConfigurationOf("packageName" to "webclient.suspending"))
            )
        val reactive =
            WebClientTarget.generate(
                GenerationRequest(
                    listOf(Books),
                    targetConfigurationOf("packageName" to "webclient.reactive", "coroutines" to "false")
                )
            )
        val sources = (suspending.artifacts + reactive.artifacts).map { artifact -> artifact.content }
        val compilation = compileKotlin(*(sources + BOOKS_CLIENT_CALLS).toTypedArray())
        withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
        val loader =
            URLClassLoader(
                arrayOf(compilation.outputDirectory.toUri().toURL()),
                GeneratedBooksClients::class.java.classLoader
            )
        fixture = loader.loadClass("webclient.fixture.BooksClientCalls")
    }

    fun call(
        name: String,
        client: WebClient,
        coroutines: Boolean,
        vararg arguments: String
    ): Any? = invoke(name, client, coroutines, *arguments)

    fun lazyGet(client: WebClient): Any? = invoke("lazyGet", client)

    private fun invoke(
        name: String,
        vararg arguments: Any
    ): Any? =
        try {
            fixture.methods
                .single { method -> method.name == name && method.parameterCount == arguments.size }
                .invoke(null, *arguments)
        } catch (exception: InvocationTargetException) {
            throw exception.targetException
        }
}

private class RecordedRequest(
    val method: HttpMethod,
    val uri: URI,
    val headers: Map<String, List<String>>,
    val body: String
)

private class Exchanges(
    private val respond: () -> ClientResponse
) : ExchangeFunction {
    val requests: MutableList<RecordedRequest> = mutableListOf()

    fun client(): WebClient =
        WebClient
            .builder()
            .baseUrl("https://library.example/api/")
            .exchangeFunction(this)
            .build()

    override fun exchange(request: ClientRequest): Mono<ClientResponse> =
        Mono.fromCallable {
            val written = MockClientHttpRequest(request.method(), request.url())
            request.writeTo(written, ExchangeStrategies.withDefaults()).block()
            val headers = buildMap { request.headers().forEach { name, values -> put(name, values.toList()) } }
            val body =
                written.bodyAsString
                    .defaultIfEmpty("")
                    .block()
                    .orEmpty()
            requests += RecordedRequest(request.method(), request.url(), headers, body)
            respond()
        }
}

private fun json(
    status: HttpStatus,
    content: String
): ClientResponse =
    ClientResponse
        .create(status)
        .header("Content-Type", "application/json")
        .body(content)
        .build()

private fun empty(status: HttpStatus): ClientResponse = ClientResponse.create(status).build()

private const val REQUEST_ID: String = "5f0c8a3e-4d5b-4a8e-9a8c-2a4f9d6c1b7e"

private val BOOKS_CLIENT_CALLS: String =
    """
    @file:JvmName("BooksClientCalls")

    package webclient.fixture

    import dev.akif.tapik.target.spring.webclient.WebClientTransport
    import dev.akif.tapik.test.fixtures.library.AuthorId
    import dev.akif.tapik.test.fixtures.library.BookId
    import dev.akif.tapik.test.fixtures.library.Books
    import dev.akif.tapik.test.fixtures.library.CreateBook
    import kotlinx.coroutines.runBlocking
    import org.springframework.web.reactive.function.client.WebClient
    import reactor.core.publisher.Mono
    import java.util.UUID

    class Suspending(client: WebClient) : webclient.suspending.books.BooksClient {
        override val booksApi: Books = Books
        override val webClientTransport: WebClientTransport = WebClientTransport(client)
    }

    class Reactive(client: WebClient) : webclient.reactive.books.BooksClient {
        override val booksApi: Books = Books
        override val webClientTransport: WebClientTransport = WebClientTransport(client)
    }

    private val requestId: UUID = UUID.fromString("$REQUEST_ID")

    private fun call(
        coroutines: Boolean,
        suspending: suspend () -> Any,
        reactive: () -> Mono<*>
    ): Any = if (coroutines) runBlocking { suspending() } else reactive().block()!!

    fun list(client: WebClient, coroutines: Boolean): Any =
        call(coroutines, { Suspending(client).list(requestId) }, { Reactive(client).list(requestId) })

    fun listPage(client: WebClient, coroutines: Boolean, page: String, authorIds: String): Any {
        val ids = authorIds.split('|').map(::AuthorId)
        return call(
            coroutines,
            { Suspending(client).list(requestId, page.toInt(), ids) },
            { Reactive(client).list(requestId, page.toInt(), ids) }
        )
    }

    fun get(client: WebClient, coroutines: Boolean, id: String): Any =
        call(
            coroutines,
            { Suspending(client).get(BookId(id), requestId) },
            { Reactive(client).get(BookId(id), requestId) }
        )

    fun create(client: WebClient, coroutines: Boolean, title: String): Any =
        call(
            coroutines,
            { Suspending(client).create(requestId, CreateBook(title, emptyList())) },
            { Reactive(client).create(requestId, CreateBook(title, emptyList())) }
        )

    fun lazyGet(client: WebClient): Any = Reactive(client).get(BookId("x"), requestId)
    """.trimIndent()
