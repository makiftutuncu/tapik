package com.example.library.ktor

import com.example.library.contract.Author
import com.example.library.generated.contract.Authors.ListResponse
import dev.akif.tapik.target.ktor.client.UnexpectedResponseException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

// tag::mock-engine[]
class LibraryKtorClientSpec :
    FunSpec({
        test("send a typed request and decode a successful response") {
            val engine =
                MockEngine {
                    respond(
                        content = """[{"id":"author-1","name":"Ursula K. Le Guin"}]""",
                        status = HttpStatusCode.OK,
                        headers =
                            headersOf(
                                HttpHeaders.ContentType to listOf("application/json"),
                                "X-API-Version" to listOf("1")
                            )
                    )
                }
            val client = LibraryAuthorsClient(HttpClient(engine) { defaultRequest { url("https://library.test/") } })

            client.list(xRequestId = "request-1", name = listOf("Ursula")) shouldBe
                ListResponse.Ok(listOf(Author("author-1", "Ursula K. Le Guin")))

            val request = engine.requestHistory.single()
            request.method shouldBe HttpMethod.Get
            request.url.toString() shouldBe "https://library.test/authors?name=Ursula&page=1"
            request.headers["X-Request-Id"] shouldBe "request-1"
            request.headers["X-Client"] shouldBe "tapik"
        }

        test("decode a declared error as a response variant") {
            val engine =
                MockEngine {
                    respond(
                        "<error>missing</error>",
                        HttpStatusCode.NotFound,
                        headersOf(HttpHeaders.ContentType, "application/xml")
                    )
                }

            LibraryAuthorsClient(HttpClient(engine)).list(xRequestId = "request-1") shouldBe
                ListResponse.NotFound("<error>missing</error>")
        }

        test("report an undeclared response as unexpected") {
            val engine = MockEngine { respond("boom", HttpStatusCode.InternalServerError) }

            val exception =
                shouldThrow<UnexpectedResponseException> {
                    LibraryAuthorsClient(HttpClient(engine)).list(xRequestId = "request-1")
                }
            exception.endpointId shouldBe "Authors.list"
            exception.response.body.decodeToString() shouldBe "boom"
        }
    })
// end::mock-engine[]
