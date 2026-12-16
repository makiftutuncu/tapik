package dev.akif.tapik.target.ktor.client

import dev.akif.tapik.Status
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

/** Calls generated Books client methods through Ktor's MockEngine. */
class KtorClientRuntimeSpec :
    FunSpec({
        val books = GeneratedBooksClient(KtorClientTarget.generate(GenerationRequest(apis = listOf(Books))).artifacts)

        test("send defaulted queries and required headers, and decode a successful response") {
            val engine = respondWith { json(HttpStatusCode.OK, """[{"id":"b1","title":"Dune","authors":[]}]""") }

            books.call("list", HttpClient(engine)).toString() shouldBe
                "Ok(body=[Book(id=BookId(value=b1), title=Dune, authors=[])])"
            val request = engine.requestHistory.single()
            request.method shouldBe HttpMethod.Get
            request.url.encodedPathAndQuery shouldBe "/books?page=1"
            request.headers["X-Request-Id"] shouldBe REQUEST_ID
        }

        test("encode explicit and repeated query values in declaration order") {
            val engine = respondWith { json(HttpStatusCode.OK, "[]") }

            books.call("listPage", HttpClient(engine), "2", "a|b c,d")

            engine.requestHistory
                .single()
                .url.encodedPathAndQuery shouldBe "/books?page=2&authorId=a&authorId=b+c%2Cd"
        }

        test("encode a path value as one segment below the configured base URL") {
            val engine = respondWith { json(HttpStatusCode.OK, """{"id":"a b/c","title":"Dune","authors":[]}""") }
            val client = HttpClient(engine) { defaultRequest { url("https://example.com/api/") } }

            books.call("get", client, "a b/c").toString() shouldBe
                "Ok(body=Book(id=BookId(value=a b/c), title=Dune, authors=[]))"
            engine.requestHistory
                .single()
                .url
                .toString() shouldBe "https://example.com/api/books/a%20b%2Fc"
        }

        test("return a declared bodyless error as a response variant even when the client expects success") {
            val engine = respondWith { respond(ByteArray(0), HttpStatusCode.NotFound) }
            val client = HttpClient(engine) { expectSuccess = true }

            books.call("get", client, "missing").toString() shouldBe "NotFound"
        }

        test("send an encoded request body and decode a created response with its header") {
            val engine =
                respondWith {
                    respond(
                        content = """{"id":"new","title":"Dune","authors":[]}""",
                        status = HttpStatusCode.Created,
                        headers =
                            headersOf(
                                HttpHeaders.ContentType to listOf("application/json; charset=UTF-8"),
                                HttpHeaders.Location to listOf("/books/new")
                            )
                    )
                }

            books.call("create", HttpClient(engine), "Dune").toString() shouldBe
                "Created(body=Book(id=BookId(value=new), title=Dune, authors=[]), location=/books/new)"
            val request = engine.requestHistory.single()
            request.method shouldBe HttpMethod.Post
            request.body.contentType.toString() shouldBe "application/json"
            request.body.toByteArray().decodeToString() shouldBe """{"title":"Dune","authorIds":[]}"""
        }

        test("decode a declared error response") {
            val engine = respondWith { respond(ByteArray(0), HttpStatusCode.BadRequest) }

            books.call("create", HttpClient(engine), "").toString() shouldBe "BadRequest"
        }

        test("report undeclared and non-conforming responses as unexpected") {
            listOf(
                respondWith { respond("boom", HttpStatusCode.InternalServerError) } to
                    "Unexpected status 500 for Books.create",
                respondWith { json(HttpStatusCode.Created, """{"id":"new","title":"Dune","authors":[]}""") } to
                    "Missing response header Location for Books.create",
                respondWith {
                    respond(
                        "Dune",
                        HttpStatusCode.Created,
                        headersOf(HttpHeaders.ContentType, "text/plain")
                    )
                } to "Unexpected response media type text/plain for Books.create",
                respondWith { json(HttpStatusCode.Created, "{not json") } to
                    "Cannot decode response body for Books.create",
                respondWith {
                    respond(
                        """{"id":"new","title":"Dune","authors":[]}""",
                        HttpStatusCode.Created,
                        headersOf(
                            HttpHeaders.ContentType to listOf("application/json", "text/plain"),
                            HttpHeaders.Location to listOf("/books/new")
                        )
                    )
                } to "Response from Books.create has ambiguous Content-Type values [application/json, text/plain]"
            ).forEach { (engine, message) ->
                val exception =
                    shouldThrow<UnexpectedResponseException> { books.call("create", HttpClient(engine), "Dune") }
                exception.message shouldContain message
                exception.endpointId shouldBe "Books.create"
            }
            val exception =
                shouldThrow<UnexpectedResponseException> {
                    books.call(
                        "create",
                        HttpClient(respondWith { respond("boom", HttpStatusCode.InternalServerError) }),
                        "Dune"
                    )
                }
            exception.response.status shouldBe Status.InternalServerError
            exception.response.body.decodeToString() shouldBe "boom"
        }

        test("accept a declared Content-Type header on an empty bodyless response only") {
            val headers = mapOf("Content-Type" to listOf("text/plain"))
            val empty = KtorClientResponse(Status.Ok, headers, byteArrayOf())
            val nonEmpty = KtorClientResponse(Status.Ok, headers, "x".encodeToByteArray())

            selectResponseBodyMediaType(empty, emptyList(), true, "Api.op", declaresContentType = true) shouldBe null
            shouldThrow<UnexpectedResponseException> {
                selectResponseBodyMediaType(empty, emptyList(), true, "Books.ping")
            }.message shouldContain "for bodyless response"
            shouldThrow<UnexpectedResponseException> {
                selectResponseBodyMediaType(nonEmpty, emptyList(), true, "Books.ping", declaresContentType = true)
            }.message shouldContain "for bodyless response"
        }

        test("snapshot captured response headers and bytes") {
            val headers = mutableMapOf("X-Test" to mutableListOf("a"))
            val bytes = byteArrayOf(1, 2)
            val response = KtorClientResponse(Status.Ok, headers, bytes)
            headers.getValue("X-Test") += "b"
            bytes[0] = 9
            response.body[1] = 9

            response.headerValues("x-test") shouldContainExactly listOf("a")
            response.body.toList() shouldContainExactly listOf<Byte>(1, 2)
            response shouldBe KtorClientResponse(Status.Ok, mapOf("X-Test" to listOf("a")), byteArrayOf(1, 2))
        }
    })

private fun respondWith(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): MockEngine =
    MockEngine(handler)

private fun MockRequestHandleScope.json(
    status: HttpStatusCode,
    content: String
): HttpResponseData = respond(content, status, headersOf(HttpHeaders.ContentType, "application/json"))
