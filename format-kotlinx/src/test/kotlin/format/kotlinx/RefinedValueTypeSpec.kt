package dev.akif.tapik.format.kotlinx

import dev.akif.tapik.*
import dev.akif.tapik.common.format.PositiveInteger
import dev.akif.tapik.valuetypes.DecodeError
import dev.akif.tapik.valuetypes.DecodeResult
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer

@Serializable(with = IsbnSerializer::class)
@JvmInline
value class Isbn private constructor(
    override val get: String
) : ValueType<String, Isbn> {
    companion object : SmartConstructor<String, Isbn>(
        constructor = ::Isbn,
        validation = { raw ->
            if (raw.length == 13 && raw.all(Char::isDigit)) {
                null
            } else {
                DecodeError("Invalid Isbn value '$raw': must be 13 digits", location = "isbn")
            }
        }
    )
}

object IsbnSerializer : ValueTypeSerializer<String, Isbn>(String.serializer(), Isbn)

object PositiveIntegerSerializer :
    ValueTypeSerializer<Int, PositiveInteger>("dev.akif.tapik.PositiveInteger", Int.serializer(), PositiveInteger)

@Serializable
data class RefinedBook(
    val isbn: Isbn,
    @Serializable(with = PositiveIntegerSerializer::class)
    val pages: PositiveInteger,
    val previous: Isbn?,
    val related: List<Isbn>,
    val editions: Map<String, Isbn>
)

private const val VALID_ISBN = "9780134685991"

class RefinedValueTypeSpec :
    FunSpec({
        val book =
            RefinedBook(
                isbn = Isbn.orThrow(VALID_ISBN),
                pages = PositiveInteger.orThrow(416),
                previous = null,
                related = listOf(Isbn.orThrow("9780321125217")),
                editions = mapOf("first" to Isbn.orThrow("9780201633610"))
            )

        test("encode refined values as their raw values") {
            jsonFormat<RefinedBook>().encode(book).decodeToString() shouldBe
                """{"isbn":"$VALID_ISBN","pages":416,"previous":null,"related":["9780321125217"],""" +
                """"editions":{"first":"9780201633610"}}"""
            jsonFormat<Isbn>().encode(Isbn.orThrow(VALID_ISBN)).decodeToString() shouldBe "\"$VALID_ISBN\""
        }

        test("decode refined values through their smart constructors") {
            val format = jsonFormat<RefinedBook>()

            format.decode(format.encode(book)) shouldBe DecodeResult.Success(book)
            jsonFormat<Isbn>().decode("\"$VALID_ISBN\"".encodeToByteArray()) shouldBe
                DecodeResult.Success(Isbn.orThrow(VALID_ISBN))
        }

        test("fail decoding with the smart constructor's message at every position") {
            val format = jsonFormat<RefinedBook>()
            val invalid =
                listOf(
                    """{"isbn":"1","pages":1,"previous":null,"related":[],"editions":{}}""" to "Invalid Isbn value '1'",
                    """{"isbn":"$VALID_ISBN","pages":0,"previous":null,"related":[],"editions":{}}""" to
                        "Invalid PositiveInteger value '0'",
                    """{"isbn":"$VALID_ISBN","pages":1,"previous":"2","related":[],"editions":{}}""" to
                        "Invalid Isbn value '2'",
                    """{"isbn":"$VALID_ISBN","pages":1,"previous":null,"related":["3"],"editions":{}}""" to
                        "Invalid Isbn value '3'",
                    """{"isbn":"$VALID_ISBN","pages":1,"previous":null,"related":[],"editions":{"a":"4"}}""" to
                        "Invalid Isbn value '4'"
                )

            invalid.forEach { (json, message) ->
                val failure = format.decode(json.encodeToByteArray()).shouldBeInstanceOf<DecodeResult.Failure>()
                failure.errors.single().message shouldContain message
            }
            jsonFormat<Isbn>()
                .decode("\"5\"".encodeToByteArray())
                .shouldBeInstanceOf<DecodeResult.Failure>()
                .errors
                .single()
                .message shouldContain "must be 13 digits"
        }

        test("keep the smart constructor's error location") {
            jsonFormat<Isbn>()
                .decode("\"5\"".encodeToByteArray())
                .shouldBeInstanceOf<DecodeResult.Failure>()
                .errors shouldBe listOf(DecodeError("Invalid Isbn value '5': must be 13 digits", location = "isbn"))
        }

        test("derive the raw schema for refined values") {
            val schema = jsonFormat<RefinedBook>().schema.shouldBeInstanceOf<ObjectSchema>()
            val string = ScalarSchema(SchemaType.STRING)

            schema.properties.getValue("isbn").schema shouldBe string
            schema.properties.getValue("pages").schema shouldBe ScalarSchema(SchemaType.INTEGER, "int32")
            schema.properties.getValue("previous").schema shouldBe NullableSchema(string)
            schema.properties.getValue("related").schema shouldBe ArraySchema(string)
            schema.properties.getValue("editions").schema shouldBe MapSchema(string, string)
            jsonFormat<Isbn>().schema shouldBe string
        }

        test("name refined descriptors explicitly or after the refined type") {
            IsbnSerializer.descriptor.serialName shouldBe "dev.akif.tapik.format.kotlinx.Isbn"
            PositiveIntegerSerializer.descriptor.serialName shouldBe "dev.akif.tapik.PositiveInteger"
        }

        test("prefer a registered schema for a refined type") {
            val registered = ScalarSchema(SchemaType.STRING, format = "isbn")
            val registry = KotlinxSchemaRegistry().withSchema<Isbn>(registered)

            jsonFormat<Isbn>(registry = registry).schema shouldBe registered
        }
    })
