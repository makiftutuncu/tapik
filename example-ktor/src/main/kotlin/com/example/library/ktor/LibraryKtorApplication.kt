package com.example.library.ktor

import com.example.library.generated.contract.Authors.authorsRoutes
import com.example.library.generated.contract.Books.booksRoutes
import com.example.library.generated.contract.Catalog.catalogRoutes
import io.ktor.server.application.Application
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.routing

// tag::install-routes[]

/** Installs the generated library routes with their handlers. */
fun Application.library() {
    routing {
        authorsRoutes(AuthorsHandler())
        booksRoutes(BooksHandler())
        catalogRoutes(CatalogHandler())
    }
}
// end::install-routes[]

/** Starts the library example with Ktor's Netty engine on port 8080. */
fun main() {
    embeddedServer(Netty, port = 8080, module = Application::library).start(wait = true)
}
