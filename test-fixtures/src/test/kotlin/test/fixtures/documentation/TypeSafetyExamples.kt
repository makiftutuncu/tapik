package dev.akif.tapik.test.fixtures.documentation

import dev.akif.tapik.*
import dev.akif.tapik.format.kotlinx.jsonBody
import dev.akif.tapik.test.fixtures.library.Book
import dev.akif.tapik.test.fixtures.library.CreateBook

class TypeSafetyExamples : Api() {
    // tag::uri-endpoint-types[]
    val bookPage = get(root / "books" / path.uuid("bookId") + query.int("page"))
    // Endpoint<Paths1<UUID>, Queries1<QueryParameter<Int, Required>>, Headers0, NoInput, DefaultOutput, Draft>
    // end::uri-endpoint-types[]

    // tag::inferred-endpoint-types[]
    val createBook = post(root / "books")
    // Endpoint<Paths0, Queries0, Headers0, NoInput, DefaultOutput, Draft>

    val createBookWithRequestId = createBook.header(header.uuid("X-Request-Id"))
    // Endpoint<Paths0, Queries0, Headers1<Header<UUID, Required>>, NoInput, DefaultOutput, Draft>

    val createBookWithBody = createBookWithRequestId.input(jsonBody<CreateBook>())
    // Endpoint<Paths0, Queries0, Headers1<Header<UUID, Required>>,
    //          BodyInput<Bodies1<Body<CreateBook>>>, DefaultOutput, Draft>

    val createdBook = createBookWithBody.output(Status.Created with jsonBody<Book>())
    // Endpoint<Paths0, Queries0, Headers1<Header<UUID, Required>>,
    //          BodyInput<Bodies1<Body<CreateBook>>>,
    //          Outputs1<Output<ExactStatus, Bodies1<Body<Book>>, Headers0>>, Draft>
    // end::inferred-endpoint-types[]
}
