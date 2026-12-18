package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.MediaType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.springframework.http.HttpStatus
import org.springframework.web.server.ResponseStatusException

class WebFluxResponsesSpec :
    FunSpec({
        test("construct encoded Spring responses") {
            val response =
                webFluxResponse(
                    status = 201,
                    headers = mapOf("Location" to listOf("/books/1")),
                    body = MediaType.Json to "{}".encodeToByteArray()
                )

            response.statusCode.value() shouldBe 201
            response.headers.getFirst("Location") shouldBe "/books/1"
            response.headers.contentType.toString() shouldBe "application/json"
            response.body?.decodeToString() shouldBe "{}"
        }

        test("add Accept to Vary only for responses with a negotiated body") {
            val body = MediaType.Json to "{}".encodeToByteArray()

            webFluxResponse(200, emptyMap(), body).headers.vary shouldBe listOf("Accept")
            webFluxResponse(200, mapOf("Vary" to listOf("Origin")), body).headers["Vary"] shouldBe
                listOf("Origin", "Accept")
            webFluxResponse(200, mapOf("vary" to listOf("accept")), body).headers["Vary"] shouldBe listOf("accept")
            webFluxResponse(200, mapOf("Vary" to listOf("*")), body).headers["Vary"] shouldBe listOf("*")
            webFluxResponse(204, emptyMap(), null).headers["Vary"] shouldBe null
        }

        test("construct target-specific request failures") {
            shouldThrow<ResponseStatusException> { webFluxBadRequest("invalid") }.statusCode shouldBe
                HttpStatus.BAD_REQUEST
            shouldThrow<ResponseStatusException> {
                webFluxUnsupportedMediaType("text/plain", "Books.create")
            }.statusCode shouldBe HttpStatus.UNSUPPORTED_MEDIA_TYPE
            shouldThrow<ResponseStatusException> {
                webFluxNotAcceptable("application/xml", "Books.get")
            }.statusCode shouldBe HttpStatus.NOT_ACCEPTABLE
        }
    })
