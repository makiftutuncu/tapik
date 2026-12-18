package com.example.library.application

import com.example.library.contract.Book
import com.example.library.generated.books.BooksClient
import com.example.library.generated.books.BooksServer
import com.example.library.generated.books.ListResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.runBlocking
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import org.springframework.web.reactive.function.client.WebClient
import java.net.URI
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path

class LibraryExampleSpec :
    FunSpec({
        test("generate every documented target from the API artifact") {
            BooksClient::class.java.isInterface shouldBe true
            BooksServer::class.java.isInterface shouldBe true
            val openApi = Path.of("target/generated/tapik/Books.openapi.yml")
            Files.isRegularFile(openApi) shouldBe true
            Files.readString(openApi) shouldContain "/books:"
        }

        test("implement the generated server in application source") {
            val response = BooksHandler().list()

            response shouldBe
                ListResponse.Ok(
                    body =
                        listOf(
                            com.example.library.contract.Book(
                                isbn = "978-0-575-07065-3",
                                title = "The Left Hand of Darkness"
                            )
                        )
                )
        }

        test("call the API through the generated RestClient") {
            val builder = RestClient.builder()
            val server = MockRestServiceServer.bindTo(builder).build()
            val client = BooksRestClient(builder, "https://library.example")

            server
                .expect(requestTo("https://library.example/books"))
                .andRespond(
                    withSuccess(
                        """[{"isbn":"978-0-575-07065-3","title":"The Left Hand of Darkness"}]""",
                        MediaType.APPLICATION_JSON
                    )
                )

            client.list() shouldBe
                ListResponse.Ok(
                    body =
                        listOf(
                            com.example.library.contract.Book(
                                isbn = "978-0-575-07065-3",
                                title = "The Left Hand of Darkness"
                            )
                        )
                )
            server.verify()
        }

        test("start the application with the generated client component") {
            SpringApplicationBuilder(LibraryApplication::class.java)
                .web(WebApplicationType.NONE)
                .properties("spring.main.banner-mode=off")
                .run()
                .use { context ->
                    context.getBean(BooksRestClient::class.java)::class shouldBe BooksRestClient::class
                }
        }

        test("call the running application through the generated WebClient and Java HttpClient clients") {
            SpringApplicationBuilder(LibraryApplication::class.java)
                .properties("spring.main.banner-mode=off", "server.port=0")
                .run()
                .use { context ->
                    val baseUrl = "http://localhost:" + context.environment.getProperty("local.server.port")
                    val expected =
                        ListResponse.Ok(
                            body = listOf(Book(isbn = "978-0-575-07065-3", title = "The Left Hand of Darkness"))
                        )

                    runBlocking { BooksWebClient(WebClient.builder(), baseUrl).list() } shouldBe expected
                    BooksJavaHttpClient(HttpClient.newHttpClient(), URI(baseUrl)).list() shouldBe expected
                }
        }
    })
