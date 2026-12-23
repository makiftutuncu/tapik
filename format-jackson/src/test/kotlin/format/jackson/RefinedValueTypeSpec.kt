package dev.akif.tapik.format.jackson

import dev.akif.tapik.*
import dev.akif.tapik.common.format.PositiveInteger
import dev.akif.tapik.common.format.SchemaDerivationException
import dev.akif.tapik.outcome.Outcome
import dev.akif.tapik.outcome.OutcomeError
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import tools.jackson.module.kotlin.jsonMapper
import tools.jackson.module.kotlin.kotlinModule

/** Marks failures produced by [Slug]'s validation. */
object SlugCause : IllegalArgumentException("not a slug")

class Slug private constructor(
    override val get: String
) : ValueType<String, Slug> {
    override fun equals(other: Any?): Boolean = other is Slug && other.get == get

    override fun hashCode(): Int = get.hashCode()

    override fun toString(): String = "Slug($get)"

    companion object : SmartConstructor<String, Slug>(
        constructor = ::Slug,
        validation = { raw ->
            if (raw.matches(Regex("[a-z0-9-]+"))) {
                null
            } else {
                OutcomeError(
                    "Invalid Slug value '$raw': must be a lowercase slug",
                    location = "slug",
                    cause = SlugCause
                )
            }
        }
    )
}

@JvmInline
value class Unguarded(
    override val get: Int
) : ValueType<Int, Unguarded> {
    companion object : SmartConstructor<Int, Unguarded>(::Unguarded)
}

data class RefinedArticle(
    val slug: Slug,
    val pages: PositiveInteger,
    val previous: PositiveInteger?,
    val related: List<Slug>,
    val counts: List<PositiveInteger>,
    val editions: Map<String, PositiveInteger>
)

class RefinedValueTypeSpec :
    FunSpec({
        val article =
            RefinedArticle(
                slug = Slug.orThrow("refined-types"),
                pages = PositiveInteger.orThrow(12),
                previous = null,
                related = listOf(Slug.orThrow("value-classes")),
                counts = listOf(PositiveInteger.orThrow(1)),
                editions = mapOf("first" to PositiveInteger.orThrow(2))
            )
        val json =
            """{"slug":"refined-types","pages":12,"previous":null,"related":["value-classes"],"counts":[1],""" +
                """"editions":{"first":2}}"""

        test("encode refined values as their raw values") {
            jsonFormat<RefinedArticle>().encode(article).decodeToString() shouldBe json
            jsonFormat<PositiveInteger>().encode(PositiveInteger.orThrow(3)).decodeToString() shouldBe "3"
            jsonFormat<Slug>().encode(Slug.orThrow("a")).decodeToString() shouldBe "\"a\""
        }

        test("decode refined values through their smart constructors") {
            jsonFormat<RefinedArticle>().decode(json.encodeToByteArray()) shouldBe Outcome.Success(article)
            jsonFormat<PositiveInteger>().decode("3".encodeToByteArray()) shouldBe
                Outcome.Success(PositiveInteger.orThrow(3))
        }

        test("fail decoding with the smart constructor's message at every position") {
            val format = jsonFormat<RefinedArticle>()
            val invalid =
                listOf(
                    json.replace("\"refined-types\"", "\"Refined\"") to "Invalid Slug value 'Refined'",
                    json.replace("\"pages\":12", "\"pages\":0") to "Invalid PositiveInteger value '0'",
                    json.replace("\"previous\":null", "\"previous\":-1") to "Invalid PositiveInteger value '-1'",
                    json.replace("[\"value-classes\"]", "[\"X\"]") to "Invalid Slug value 'X'",
                    json.replace("\"counts\":[1]", "\"counts\":[-2]") to "Invalid PositiveInteger value '-2'",
                    json.replace("\"first\":2", "\"first\":-3") to "Invalid PositiveInteger value '-3'"
                )

            invalid.forEach { (body, message) ->
                format
                    .decode(body.encodeToByteArray())
                    .shouldBeInstanceOf<Outcome.Failure>()
                    .errors
                    .single()
                    .message shouldContain message
            }
            jsonFormat<PositiveInteger>()
                .decode("0".encodeToByteArray())
                .shouldBeInstanceOf<Outcome.Failure>()
                .errors
                .single()
                .message shouldContain "must be greater than zero"
        }

        test("keep the smart constructor's error location and cause") {
            val error =
                jsonFormat<RefinedArticle>()
                    .decode(json.replace("\"refined-types\"", "\"Refined\"").encodeToByteArray())
                    .shouldBeInstanceOf<Outcome.Failure>()
                    .errors
                    .single()

            error shouldBe
                OutcomeError(
                    message = "Invalid Slug value 'Refined': must be a lowercase slug",
                    location = "slug",
                    cause = SlugCause
                )
        }

        test("derive the raw schema for refined values") {
            val schema = jsonFormat<RefinedArticle>().schema.shouldBeInstanceOf<ObjectSchema>()
            val string = ScalarSchema(SchemaType.STRING)
            val int = ScalarSchema(SchemaType.INTEGER, "int32")

            schema.properties.getValue("slug").schema shouldBe string
            schema.properties.getValue("pages").schema shouldBe int
            schema.properties.getValue("previous").schema shouldBe NullableSchema(int)
            schema.properties.getValue("related").schema shouldBe ArraySchema(string)
            schema.properties.getValue("counts").schema shouldBe ArraySchema(int)
            schema.properties.getValue("editions").schema shouldBe MapSchema(string, int)
            jsonFormat<PositiveInteger>().schema shouldBe int
            jsonFormat<Slug>().schema shouldBe string
        }

        test("reject refined types whose constructors bypass validation") {
            shouldThrow<SchemaDerivationException> { jsonFormat<Unguarded>() }
                .message shouldContain "only private constructors"
        }

        test("reject refined map keys") {
            shouldThrow<SchemaDerivationException> { jsonFormat<Map<Slug, Int>>() }
        }

        test("prefer a registered schema for a refined type") {
            val registered = ScalarSchema(SchemaType.STRING, format = "slug")

            jsonFormat<Slug>(registry = JacksonSchemaRegistry().withSchema<Slug>(registered)).schema shouldBe
                registered
        }

        test("support supplied mappers that register the refined value type module") {
            val mapper = jsonMapper { addModules(kotlinModule(), TapikValueTypeModule) }
            val format = jsonFormat<RefinedArticle>(mapper)

            format.decode(json.encodeToByteArray()) shouldBe Outcome.Success(article)
            format.encode(article).decodeToString() shouldBe json
        }

        test("reject supplied mappers without the refined value type module") {
            val mapper = jsonMapper { addModule(kotlinModule()) }

            shouldThrow<SchemaDerivationException> { jsonFormat<RefinedArticle>(mapper) }
                .message shouldContain "TapikValueTypeModule"
        }
    })
