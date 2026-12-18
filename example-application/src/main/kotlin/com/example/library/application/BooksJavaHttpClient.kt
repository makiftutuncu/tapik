package com.example.library.application

import com.example.library.contract.Books
import com.example.library.generated.books.BooksJdkClient
import dev.akif.tapik.target.java.httpclient.JavaHttpClientTransport
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration

class BooksJavaHttpClient(
    httpClient: HttpClient,
    baseUri: URI,
    timeout: Duration = Duration.ofSeconds(5)
) : BooksJdkClient {
    override val booksApi: Books = Books

    override val javaHttpClientTransport: JavaHttpClientTransport =
        JavaHttpClientTransport(httpClient, baseUri) { request ->
            request.timeout(timeout)
        }
}
