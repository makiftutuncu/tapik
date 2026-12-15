package com.example.library.ktor

import com.example.library.contract.Authors
import com.example.library.generated.contract.Authors.AuthorsClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.defaultRequest

// tag::client[]

/** Calls the library authors API through the generated Ktor client and the caller's [httpClient]. */
class LibraryAuthorsClient(
    override val httpClient: HttpClient
) : AuthorsClient {
    override val authorsApi: Authors = Authors()
}

/** Creates a client for the library running at [baseUrl]; the caller closes the returned [HttpClient]. */
fun libraryHttpClient(baseUrl: String = "http://localhost:8080/"): HttpClient =
    HttpClient(CIO) {
        defaultRequest { url(baseUrl) }
    }
// end::client[]
