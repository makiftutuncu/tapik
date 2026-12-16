package com.example.library.ktor

import com.example.library.contract.Author
import com.example.library.contract.Authors
import com.example.library.contract.Book
import com.example.library.contract.Books
import com.example.library.contract.Catalog
import com.example.library.contract.CreateAuthor
import com.example.library.generated.contract.Authors.AuthorsServer
import com.example.library.generated.contract.Authors.CreateResponse
import com.example.library.generated.contract.Books.BooksServer
import com.example.library.generated.contract.Catalog.CatalogServer
import com.example.library.generated.contract.Authors.ListResponse as AuthorsListResponse
import com.example.library.generated.contract.Books.ListResponse as BooksListResponse
import com.example.library.generated.contract.Catalog.ListResponse as CatalogListResponse

// tag::authors-handler[]

/** Serves the authors API from an in-memory list. */
class AuthorsHandler : AuthorsServer {
    override val authorsApi: Authors = Authors()

    private val authors = listOf(Author(id = "author-1", name = "Ursula K. Le Guin"))

    override suspend fun list(
        xRequestId: String,
        name: List<String>?,
        page: Int
    ): AuthorsListResponse {
        val matching = authors.filter { author -> name == null || author.name in name }
        return if (matching.isEmpty()) {
            AuthorsListResponse.NotFound(body = "<error>${"No authors match $name".escapeXml()}</error>")
        } else {
            AuthorsListResponse.Ok(body = matching)
        }
    }

    override suspend fun create(
        xRequestId: String,
        body: CreateAuthor
    ): CreateResponse =
        if (body.name.isBlank()) {
            CreateResponse.BadRequest
        } else {
            CreateResponse.Created(
                body = Author(id = "author-2", name = body.name),
                location = "/authors/author-2"
            )
        }
}
// end::authors-handler[]

/** Serves the books API from a fixed list. */
class BooksHandler : BooksServer {
    override val booksApi: Books = Books

    override suspend fun list(): BooksListResponse =
        BooksListResponse.Ok(
            body = listOf(Book(isbn = "978-0-575-07065-3", title = "The Left Hand of Darkness"))
        )
}

/** Serves the catalog API. */
class CatalogHandler : CatalogServer {
    override val catalogApi: Catalog = Catalog()

    override suspend fun list(): CatalogListResponse = CatalogListResponse.Ok
}

private fun String.escapeXml(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
