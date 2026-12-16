package com.example.library.ktor

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication

// tag::test-application[]
class LibraryKtorExampleSpec :
    FunSpec({
        test("serve a successful request through the generated routes") {
            testApplication {
                application { library() }

                val response =
                    client.get("/authors") {
                        header("X-Request-Id", "request-1")
                        header("X-Client", "tapik")
                    }

                response.status shouldBe HttpStatusCode.OK
                response.headers["X-API-Version"] shouldBe "1"
                response.bodyAsText() shouldBe """[{"id":"author-1","name":"Ursula K. Le Guin"}]"""
            }
        }

        test("reject invalid input as a bad request") {
            testApplication {
                application { library() }

                val malformedPage =
                    client.get("/authors?page=first") {
                        header("X-Request-Id", "request-2")
                        header("X-Client", "tapik")
                    }
                malformedPage.status shouldBe HttpStatusCode.BadRequest
                malformedPage.bodyAsText() shouldContain "Cannot decode Authors.list query page"

                val wrongClient =
                    client.get("/authors") {
                        header("X-Request-Id", "request-3")
                        header("X-Client", "curl")
                    }
                wrongClient.status shouldBe HttpStatusCode.BadRequest
                wrongClient.bodyAsText() shouldBe "Authors.list header X-Client does not match its fixed value"
            }
        }

        test("serve a declared error with its status and body") {
            testApplication {
                application { library() }

                val response =
                    client.get("/authors?name=Nobody") {
                        header("X-Request-Id", "request-4")
                        header("X-Client", "tapik")
                    }

                response.status shouldBe HttpStatusCode.NotFound
                response.headers[HttpHeaders.ContentType] shouldBe "application/xml"
                response.bodyAsText() shouldBe "<error>No authors match [Nobody]</error>"
            }
        }
    })
// end::test-application[]

class LibraryKtorCreateSpec :
    FunSpec({
        test("encode a created response with its location header") {
            testApplication {
                application { library() }

                val response =
                    client.post("/authors") {
                        header("X-Request-Id", "request-5")
                        contentType(ContentType.Application.Json)
                        setBody("""{"name":"Octavia E. Butler"}""")
                    }

                response.status shouldBe HttpStatusCode.Created
                response.headers[HttpHeaders.Location] shouldBe "/authors/author-2"
                response.bodyAsText() shouldBe """{"id":"author-2","name":"Octavia E. Butler"}"""
            }
        }
    })

class LibraryKtorErrorSpec :
    FunSpec({
        test("escape request text inside a declared XML error body") {
            testApplication {
                application { library() }

                val response =
                    client.get("/authors?name=Smith%20%26%20%3CJones%3E") {
                        header("X-Request-Id", "request-6")
                        header("X-Client", "tapik")
                    }

                response.status shouldBe HttpStatusCode.NotFound
                response.bodyAsText() shouldBe "<error>No authors match [Smith &amp; &lt;Jones&gt;]</error>"
            }
        }
    })
