package dev.akif.tapik.target.java.httpclient

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.akif.tapik.Status
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.targetConfigurationOf
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jetbrains.kotlin.cli.common.ExitCode
import java.lang.reflect.InvocationTargetException
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLClassLoader
import java.net.http.HttpClient
import java.util.concurrent.CopyOnWriteArrayList

/** Calls generated Books client methods against the JDK's built-in HTTP server. */
class JavaHttpClientRuntimeSpec :
    FunSpec({
        val books = GeneratedBooksClient()
        val server = RecordingServer()
        afterSpec { server.stop() }
        beforeTest { server.reset() }

        test("send defaulted queries and required headers, and decode a successful response") {
            server.respond(200, """[{"id":"b1","title":"Dune","authors":[]}]""", "Content-Type" to "application/json")

            books.call("list", server.base("/api")).toString() shouldBe
                "Ok(body=[Book(id=BookId(value=b1), title=Dune, authors=[])])"
            val request = server.requests.single()
            request.method shouldBe "GET"
            request.uri shouldBe "/api/books?page=1"
            request.headers["X-request-id"] shouldBe listOf(REQUEST_ID)
        }

        test("encode path and repeated query values once, keeping only unreserved characters") {
            server.respond(200, "[]", "Content-Type" to "application/json")
            books.call("listPage", server.base("/api/"), "2", "a|b c,d~")
            server.requests.single().uri shouldBe "/api/books?page=2&authorId=a&authorId=b%20c%2Cd~"

            server.reset()
            server.respond(200, """{"id":"a b/c","title":"Dune","authors":[]}""", "Content-Type" to "application/json")
            books.call("get", server.base(""), "a b/c").toString() shouldBe
                "Ok(body=Book(id=BookId(value=a b/c), title=Dune, authors=[]))"
            server.requests.single().uri shouldBe "/books/a%20b%2Fc"
        }

        test("retain a base query before endpoint queries") {
            server.respond(200, "[]", "Content-Type" to "application/json")
            books.call("list", server.base("/api?tenant=a%2Bb"))
            server.requests.single().uri shouldBe "/api/books?tenant=a%2Bb&page=1"
        }

        test("send an encoded request body and decode a created response with its header") {
            server.respond(
                201,
                """{"id":"new","title":"Dune","authors":[]}""",
                "Content-Type" to "application/json; charset=UTF-8",
                "Location" to "/books/new"
            )

            books.call("create", server.base("/api"), "Dune").toString() shouldBe
                "Created(body=Book(id=BookId(value=new), title=Dune, authors=[]), location=/books/new)"
            val request = server.requests.single()
            request.method shouldBe "POST"
            request.headers["Content-type"] shouldBe listOf("application/json")
            request.body shouldBe """{"title":"Dune","authorIds":[]}"""
        }

        test("apply the request customizer after endpoint headers") {
            server.respond(404, "")

            books.call("getAuthorized", server.base("/api"), "x").toString() shouldBe "NotFound"
            server.requests
                .single()
                .headers["Authorization"] shouldBe listOf("Bearer token")
        }

        test("decode declared bodyless error responses") {
            server.respond(404, "")
            books.call("get", server.base("/api"), "missing").toString() shouldBe "NotFound"

            server.respond(400, "")
            books.call("create", server.base("/api"), "").toString() shouldBe "BadRequest"
        }

        test("report undeclared and non-conforming responses as unexpected") {
            listOf(
                Triple(500, "boom", emptyArray<Pair<String, String>>()) to "Unexpected status 500 for Books.create",
                Triple(
                    201,
                    """{"id":"new","title":"Dune","authors":[]}""",
                    arrayOf("Content-Type" to "application/json")
                ) to
                    "Missing response header Location for Books.create",
                Triple(201, "Dune", arrayOf("Content-Type" to "text/plain", "Location" to "/books/new")) to
                    "Unexpected response media type text/plain for Books.create",
                Triple(201, "{not json", arrayOf("Content-Type" to "application/json", "Location" to "/books/new")) to
                    "Cannot decode response body for Books.create"
            ).forEach { (response, message) ->
                server.reset()
                server.respond(response.first, response.second, *response.third)
                val exception =
                    shouldThrow<UnexpectedResponseException> { books.call("create", server.base("/api"), "Dune") }
                exception.message shouldContain message
                exception.endpointId shouldBe "Books.create"
            }
            server.reset()
            server.respond(500, "boom")
            val exception =
                shouldThrow<UnexpectedResponseException> { books.call("create", server.base("/api"), "Dune") }
            exception.response.status shouldBe Status.InternalServerError
            exception.response.body.decodeToString() shouldBe "boom"
        }

        test("snapshot captured response headers and bytes") {
            val headers = mutableMapOf("X-Test" to mutableListOf("a"))
            val bytes = byteArrayOf(1, 2)
            val response = JavaHttpClientResponse(Status.Ok, headers, bytes)
            headers.getValue("X-Test") += "b"
            bytes[0] = 9
            response.body[1] = 9

            response.headerValues("x-test") shouldContainExactly listOf("a")
            response.body.toList() shouldContainExactly listOf<Byte>(1, 2)
        }

        test("reject a relative base URI") {
            shouldThrow<IllegalArgumentException> {
                JavaHttpClientTransport(HttpClient.newHttpClient(), URI("/api"))
            }.message shouldBe "Base URI must be absolute and hierarchical, but was /api"
        }
    })

private class GeneratedBooksClient {
    private val fixture: Class<*>

    init {
        val artifacts =
            JavaHttpClientTarget
                .generate(GenerationRequest(listOf(Books), targetConfigurationOf("packageName" to "jdkclient.fixture")))
                .artifacts
        val compilation =
            compileKotlin(
                *(
                    artifacts.map { artifact ->
                        artifact.content
                    } + BOOKS_CLIENT_CALLS
                ).toTypedArray()
            )
        withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
        val loader =
            URLClassLoader(
                arrayOf(compilation.outputDirectory.toUri().toURL()),
                GeneratedBooksClient::class.java.classLoader
            )
        fixture = loader.loadClass("jdkclient.fixture.calls.BooksClientCalls")
    }

    fun call(
        name: String,
        baseUri: String,
        vararg arguments: String
    ): Any? =
        try {
            fixture.methods
                .single { method -> method.name == name && method.parameterCount == arguments.size + 1 }
                .invoke(null, baseUri, *arguments)
        } catch (exception: InvocationTargetException) {
            throw exception.targetException
        }
}

private class RecordedRequest(
    val method: String,
    val uri: String,
    val headers: Map<String, List<String>>,
    val body: String
)

private class RecordingServer {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val responses = CopyOnWriteArrayList<Triple<Int, String, List<Pair<String, String>>>>()
    val requests: MutableList<RecordedRequest> = CopyOnWriteArrayList()

    init {
        server.createContext("/") { exchange -> handle(exchange) }
        server.start()
    }

    fun base(pathAndQuery: String): String = "http://127.0.0.1:${server.address.port}$pathAndQuery"

    fun respond(
        status: Int,
        body: String,
        vararg headers: Pair<String, String>
    ) {
        responses += Triple(status, body, headers.toList())
    }

    fun reset() {
        requests.clear()
        responses.clear()
    }

    fun stop() = server.stop(0)

    private fun handle(exchange: HttpExchange) {
        exchange.use {
            requests +=
                RecordedRequest(
                    method = exchange.requestMethod,
                    uri =
                        exchange.requestURI.rawPath + (
                            exchange.requestURI.rawQuery?.let { query ->
                                "?$query"
                            } ?: ""
                        ),
                    headers = exchange.requestHeaders.mapValues { (_, values) -> values.toList() },
                    body = exchange.requestBody.readAllBytes().decodeToString()
                )
            val (status, body, headers) = responses.removeFirst()
            headers.forEach { (name, value) -> exchange.responseHeaders.add(name, value) }
            val bytes = body.encodeToByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) exchange.responseBody.write(bytes)
        }
    }
}

private const val REQUEST_ID: String = "5f0c8a3e-4d5b-4a8e-9a8c-2a4f9d6c1b7e"

private val BOOKS_CLIENT_CALLS: String =
    """
    @file:JvmName("BooksClientCalls")

    package jdkclient.fixture.calls

    import dev.akif.tapik.target.java.httpclient.JavaHttpClientTransport
    import dev.akif.tapik.test.fixtures.library.AuthorId
    import dev.akif.tapik.test.fixtures.library.BookId
    import dev.akif.tapik.test.fixtures.library.Books
    import dev.akif.tapik.test.fixtures.library.CreateBook
    import jdkclient.fixture.books.BooksClient
    import java.net.URI
    import java.net.http.HttpClient
    import java.util.UUID

    class Client(override val javaHttpClientTransport: JavaHttpClientTransport) : BooksClient {
        override val booksApi: Books = Books
    }

    private val httpClient: HttpClient = HttpClient.newHttpClient()
    private val requestId: UUID = UUID.fromString("$REQUEST_ID")

    private fun client(baseUri: String): Client = Client(JavaHttpClientTransport(httpClient, URI(baseUri)))

    fun list(baseUri: String): Any = client(baseUri).list(requestId)

    fun listPage(baseUri: String, page: String, authorIds: String): Any =
        client(baseUri).list(requestId, page.toInt(), authorIds.split('|').map(::AuthorId))

    fun get(baseUri: String, id: String): Any = client(baseUri).get(BookId(id), requestId)

    fun getAuthorized(baseUri: String, id: String): Any =
        Client(
            JavaHttpClientTransport(httpClient, URI(baseUri)) { request ->
                request.header("Authorization", "Bearer token")
            }
        ).get(BookId(id), requestId)

    fun create(baseUri: String, title: String): Any = client(baseUri).create(requestId, CreateBook(title, emptyList()))
    """.trimIndent()
