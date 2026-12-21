package dev.akif.tapik.common.format

import dev.akif.tapik.Format
import dev.akif.tapik.ScalarSchema
import dev.akif.tapik.SchemaType
import dev.akif.tapik.outcome.Outcome
import dev.akif.tapik.outcome.OutcomeError
import dev.akif.tapik.valuetypes.RefinementException
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.reflect.typeOf

/** Marks failures produced by [Slug]'s validation. */
object SlugCause : IllegalArgumentException("not a slug")

class Slug private constructor(
    override val get: String
) : ValueType<String, Slug> {
    override fun equals(other: Any?): Boolean = other is Slug && other.get == get

    override fun hashCode(): Int = get.hashCode()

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
value class Unconstructible private constructor(
    override val get: Int
) : ValueType<Int, Unconstructible>

@JvmInline
value class Unguarded(
    override val get: Int
) : ValueType<Int, Unguarded> {
    companion object : SmartConstructor<Int, Unguarded>(::Unguarded)
}

class PartlyGuarded private constructor(
    override val get: Int
) : ValueType<Int, PartlyGuarded> {
    constructor(raw: String) : this(raw.toInt())

    companion object : SmartConstructor<Int, PartlyGuarded>(::PartlyGuarded)
}

class RefinedValueTypesSpec :
    FunSpec({
        test("ships portable outcomes independently of the value-type factories") {
            val valueTypes = listOf(ValueType::class, SmartConstructor::class, RefinementException::class)
            val outcomes = listOf(Outcome::class, OutcomeError::class)

            valueTypes.map { it.java.packageName }.distinct() shouldBe listOf("dev.akif.tapik.valuetypes")
            outcomes.map { it.java.packageName }.distinct() shouldBe listOf("dev.akif.tapik.outcome")
            val valueTypeSource = valueTypes.map { it.java.protectionDomain.codeSource.location }.distinct().single()
            val outcomeSource = outcomes.map { it.java.protectionDomain.codeSource.location }.distinct().single()
            (valueTypeSource != outcomeSource) shouldBe true
        }

        context("SmartConstructor") {
            test("constructs valid raw values") {
                PositiveInteger.of(1) shouldBe Outcome.Success(PositiveInteger.orThrow(1))
                PositiveInteger.orNull(2) shouldBe PositiveInteger.orThrow(2)
                PositiveInteger.orThrow(3) shouldBe PositiveInteger.orThrow(3)
            }

            test("names the refined type, the raw value, and the validation error") {
                PositiveInteger.of(0) shouldBe
                    Outcome.Failure(
                        OutcomeError("Invalid PositiveInteger value '0': must be greater than zero")
                    )
                PositiveInteger.orNull(0) shouldBe null
                val exception = shouldThrow<RefinementException> { PositiveInteger.orThrow(-1) }
                exception.message shouldBe "Invalid PositiveInteger value '-1': must be greater than zero"
                exception.errors shouldBe
                    listOf(OutcomeError("Invalid PositiveInteger value '-1': must be greater than zero"))
            }

            test("keep the use-site error's location and cause") {
                val error =
                    OutcomeError(
                        message = "Invalid Slug value 'A': must be a lowercase slug",
                        location = "slug",
                        cause = SlugCause
                    )

                Slug.of("A") shouldBe Outcome.Failure(error)
                shouldThrow<RefinementException> { Slug.orThrow("A") }.cause shouldBe SlugCause
            }
        }

        context("refinedValueTypeOf") {
            test("resolves a value class's raw type and smart constructor") {
                val refined = requireNotNull(refinedValueTypeOf(PositiveInteger::class))

                refined.type shouldBe PositiveInteger::class
                refined.rawType shouldBe typeOf<Int>()
                refined.constructor shouldBe PositiveInteger
                refined.decode(4) shouldBe Outcome.Success(PositiveInteger.orThrow(4))
                refined.encode(PositiveInteger.orThrow(4)) shouldBe 4
            }

            test("resolves an ordinary class") {
                val refined = requireNotNull(refinedValueTypeOf(Slug::class))

                refined.rawType shouldBe typeOf<String>()
                (refined.decode("Not a slug") as Outcome.Failure).errors.single().message shouldBe
                    "Invalid Slug value 'Not a slug': must be a lowercase slug"
            }

            test("ignores types that are not refined") {
                refinedValueTypeOf(String::class) shouldBe null
            }

            test("rejects a refined type without a smart constructor companion") {
                shouldThrow<SchemaDerivationException> { refinedValueTypeOf(Unconstructible::class) }
                    .message shouldContain "SmartConstructor companion"
            }

            test("rejects a refined type with a non-private constructor") {
                listOf(Unguarded::class, PartlyGuarded::class).forEach { type ->
                    shouldThrow<SchemaDerivationException> { refinedValueTypeOf(type) }
                        .message shouldContain "only private constructors"
                }
            }
        }

        context("decodeCatching") {
            test("return refinement errors found in an exception's cause chain unchanged") {
                val error = OutcomeError("refined", location = "$.slug")

                decodeCatching<String>("failed") {
                    throw IllegalStateException("wrapper", RefinementException(listOf(error)))
                } shouldBe Outcome.Failure(error)
            }
        }

        context("Format.refined") {
            val positiveIntegers: Format<PositiveInteger, String> = Format.int.refined(PositiveInteger)

            test("keeps the raw representation and schema") {
                positiveIntegers.schema shouldBe ScalarSchema(SchemaType.INTEGER, "int32")
                positiveIntegers.encode(PositiveInteger.orThrow(42)) shouldBe "42"
                positiveIntegers.decode("42") shouldBe Outcome.Success(PositiveInteger.orThrow(42))
            }

            test("fails decoding through the smart constructor") {
                positiveIntegers.decode("0") shouldBe
                    Outcome.Failure(
                        OutcomeError("Invalid PositiveInteger value '0': must be greater than zero")
                    )
            }

            test("keeps raw decoding failures") {
                (positiveIntegers.decode("zero") is Outcome.Failure) shouldBe true
            }
        }
    })
