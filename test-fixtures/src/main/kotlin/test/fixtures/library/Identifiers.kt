package dev.akif.tapik.test.fixtures.library

import dev.akif.tapik.StringFormat
import dev.akif.tapik.format
import kotlinx.serialization.Serializable

// tag::book-id-type[]

/** A book identifier serialized as [value]. */
@JvmInline
@Serializable
value class BookId(
    val value: String
)
// end::book-id-type[]

/** An author identifier serialized as [value]. */
@JvmInline
@Serializable
value class AuthorId(
    val value: String
)

/** A rental identifier serialized as [value]. */
@JvmInline
@Serializable
value class RentalId(
    val value: String
)

// tag::book-id-format[]

/** String representation of [BookId] used by URI parameters. */
val bookIdFormat: StringFormat<BookId> =
    format.string
        .transform(decode = ::BookId, encode = BookId::value)
        .named("BookId")
// end::book-id-format[]

/** String representation of [AuthorId] used by URI parameters. */
val authorIdFormat: StringFormat<AuthorId> =
    format.string
        .transform(decode = ::AuthorId, encode = AuthorId::value)
        .named("AuthorId")

/** String representation of [RentalId] used by URI parameters. */
val rentalIdFormat: StringFormat<RentalId> =
    format.string
        .transform(decode = ::RentalId, encode = RentalId::value)
        .named("RentalId")
