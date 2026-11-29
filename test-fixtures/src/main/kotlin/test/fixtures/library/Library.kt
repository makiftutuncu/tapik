package dev.akif.tapik.test.fixtures.library

import dev.akif.tapik.Api

// tag::api-composition[]

/** All library operations composed without changing the standalone domain APIs. */
object Library : Api() {
    val authors by including(Authors)
    val books by including(Books)
    val rentals by including(Rentals)
}
// end::api-composition[]
