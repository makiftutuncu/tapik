package com.example.library.webflux

import io.kotest.core.spec.style.FunSpec
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient

class LibraryWebFluxExampleSpec :
    FunSpec({
        lateinit var context: ConfigurableApplicationContext
        lateinit var client: WebTestClient

        beforeSpec {
            context =
                SpringApplicationBuilder(LibraryWebFluxApplication::class.java)
                    .web(WebApplicationType.REACTIVE)
                    .properties("server.port=0")
                    .run()
            client = WebTestClient.bindToApplicationContext(context).build()
        }

        afterSpec { context.close() }

        test("serve a successful request through the generated controller") {
            client
                .get()
                .uri("/authors")
                .header("X-Request-Id", "request-1")
                .header("X-Client", "tapik")
                .exchange()
                .expectStatus()
                .isOk
                .expectHeader()
                .valueEquals("X-API-Version", "1")
                .expectBody(String::class.java)
                .isEqualTo("""[{"id":"author-1","name":"Ursula K. Le Guin"}]""")
        }

        test("reject invalid input as a bad request") {
            client
                .get()
                .uri("/authors?page=first")
                .header("X-Request-Id", "request-2")
                .header("X-Client", "tapik")
                .exchange()
                .expectStatus()
                .isBadRequest
            client
                .get()
                .uri("/authors")
                .header("X-Request-Id", "request-3")
                .header("X-Client", "curl")
                .exchange()
                .expectStatus()
                .isBadRequest
        }

        test("serve a declared error with its status and body") {
            client
                .get()
                .uri("/authors?name=Nobody")
                .header("X-Request-Id", "request-4")
                .header("X-Client", "tapik")
                .exchange()
                .expectStatus()
                .isEqualTo(HttpStatus.NOT_FOUND)
                .expectHeader()
                .valueEquals(HttpHeaders.CONTENT_TYPE, "application/xml")
                .expectBody(String::class.java)
                .isEqualTo("<error>No authors match [Nobody]</error>")
        }

        test("encode a created response with its location header") {
            client
                .post()
                .uri("/authors")
                .header("X-Request-Id", "request-5")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""{"name":"Octavia E. Butler"}""")
                .exchange()
                .expectStatus()
                .isCreated
                .expectHeader()
                .valueEquals(HttpHeaders.LOCATION, "/authors/author-2")
                .expectBody(String::class.java)
                .isEqualTo("""{"id":"author-2","name":"Octavia E. Butler"}""")
        }

        test("register one generated controller per handler") {
            client
                .get()
                .uri("/books")
                .exchange()
                .expectStatus()
                .isOk
                .expectBody(String::class.java)
                .isEqualTo("""[{"isbn":"978-0-575-07065-3","title":"The Left Hand of Darkness"}]""")
        }
    })
