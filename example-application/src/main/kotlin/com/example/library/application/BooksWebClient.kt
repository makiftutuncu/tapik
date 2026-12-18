package com.example.library.application

import com.example.library.contract.Books
import com.example.library.generated.books.BooksReactiveClient
import dev.akif.tapik.target.spring.webclient.WebClientTransport
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient

@Component
class BooksWebClient(
    builder: WebClient.Builder,
    @Value("\${library.books.base-url:http://localhost:8080}") baseUrl: String
) : BooksReactiveClient {
    override val booksApi: Books = Books

    override val webClientTransport: WebClientTransport =
        WebClientTransport(builder.baseUrl(baseUrl).build())
}
