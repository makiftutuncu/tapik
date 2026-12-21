package dev.akif.tapik.test.fixtures.documentation

import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import dev.akif.tapik.*
import dev.akif.tapik.common.format.refined
import dev.akif.tapik.format.gson.withTapikTypes
import dev.akif.tapik.format.jackson.TapikValueTypeModule
import dev.akif.tapik.format.kotlinx.ValueTypeSerializer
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
import tools.jackson.module.kotlin.jsonMapper
import tools.jackson.module.kotlin.kotlinModule
import dev.akif.tapik.format.gson.jsonBody as gsonJsonBody
import dev.akif.tapik.format.jackson.jsonBody as jacksonJsonBody
import dev.akif.tapik.format.kotlinx.jsonBody as kotlinxJsonBody

// tag::refined-type[]

/** A 13-digit ISBN. */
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
                DecodeError("Invalid ISBN '$raw': must contain exactly 13 digits")
            }
        }
    )
}
// end::refined-type[]

// tag::refined-positive-integer[]

/** An [Int] greater than zero. */
@JvmInline
value class PositiveInteger private constructor(
    override val get: Int
) : ValueType<Int, PositiveInteger> {
    companion object : SmartConstructor<Int, PositiveInteger>(
        constructor = ::PositiveInteger,
        validation = { raw -> if (raw > 0) null else DecodeError("Expected a positive integer, got $raw") }
    )
}
// end::refined-positive-integer[]

// tag::refined-kotlinx-serializer[]

/** Serializes [Isbn] as its raw string and deserializes it through [Isbn.Companion]. */
object IsbnSerializer : ValueTypeSerializer<String, Isbn>(String.serializer(), Isbn)
// end::refined-kotlinx-serializer[]

// tag::refined-model[]
@Serializable
internal data class Edition(
    val isbn: Isbn,
    val previous: Isbn?,
    val translations: List<Isbn>
)
// end::refined-model[]

// tag::refined-parameters[]
private val isbnFormat: StringFormat<Isbn> = format.string.refined(Isbn)
private val pageFormat: StringFormat<PositiveInteger> = format.int.refined(PositiveInteger)

class EditionRoutes : Api() {
    val get by
        get(
            root / "editions" / path("isbn", isbnFormat) +
                query("page", pageFormat).optional(default = PositiveInteger.orThrow(1))
        )
}
// end::refined-parameters[]

class RefinedValueTypeExamplesSpec :
    FunSpec({
        test("construct refined values through their smart constructors") {
            // tag::refined-construction[]
            Isbn.of("9780134685991") // DecodeResult.Success(Isbn(get=9780134685991))
            Isbn.of("42") // DecodeResult.Failure: Invalid ISBN '42': must contain exactly 13 digits
            Isbn.orNull("42") // null
            Isbn.orThrow("9780134685991") // Isbn(get=9780134685991), or throws RefinementException
            // end::refined-construction[]

            Isbn.of("9780134685991") shouldBe DecodeResult.Success(Isbn.orThrow("9780134685991"))
            Isbn.of("42") shouldBe
                DecodeResult.Failure(DecodeError("Invalid ISBN '42': must contain exactly 13 digits"))
            Isbn.orNull("42") shouldBe null
        }

        test("use refined values in URI parameters") {
            isbnFormat.schema shouldBe ScalarSchema(SchemaType.STRING)
            isbnFormat.decode("42").shouldBeInstanceOf<DecodeResult.Failure>()
            pageFormat.decode("0").shouldBeInstanceOf<DecodeResult.Failure>()
            pageFormat.decode("2") shouldBe DecodeResult.Success(PositiveInteger.orThrow(2))
            EditionRoutes().endpoints.size shouldBe 1
        }

        test("use refined values in bodies of every format integration") {
            val json = """{"isbn":"9780134685991","previous":null,"translations":["9780321125217"]}"""
            val invalid = json.replace("9780321125217", "42")
            val edition = Edition(Isbn.orThrow("9780134685991"), null, listOf(Isbn.orThrow("9780321125217")))

            // tag::refined-bodies[]
            val kotlinxBody = kotlinxJsonBody<Edition>()
            val jacksonBody = jacksonJsonBody<Edition>()
            val gsonBody = gsonJsonBody<Edition>()
            // end::refined-bodies[]

            // tag::refined-custom-instances[]
            val mapper = jsonMapper { addModules(kotlinModule(), TapikValueTypeModule) }
            val gson =
                GsonBuilder()
                    .setFieldNamingPolicy(FieldNamingPolicy.IDENTITY)
                    .withTapikTypes()
                    .create()
            // end::refined-custom-instances[]

            listOf(
                kotlinxBody.format,
                jacksonBody.format,
                gsonBody.format,
                jacksonJsonBody<Edition>(format = mapper).format,
                gsonJsonBody<Edition>(format = gson).format
            ).forEach { format ->
                format.decode(json.encodeToByteArray()) shouldBe DecodeResult.Success(edition)
                format
                    .decode(invalid.encodeToByteArray())
                    .shouldBeInstanceOf<DecodeResult.Failure>()
                    .errors
                    .single()
                    .message shouldContain "Invalid ISBN '42'"
                val schema = format.schema.shouldBeInstanceOf<ObjectSchema>()
                schema.properties.keys shouldBe setOf("isbn", "previous", "translations")
                schema.properties.getValue("isbn").schema shouldBe ScalarSchema(SchemaType.STRING)
                schema.properties.getValue("translations").schema shouldBe
                    ArraySchema(ScalarSchema(SchemaType.STRING))
            }
        }
    })
