package dev.akif.tapik.common.format

import dev.akif.tapik.format
import dev.akif.tapik.outcome.Outcome
import dev.akif.tapik.outcome.OutcomeError
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

class SharedOutcomeSpec :
    FunSpec({
        test("smart constructors and formats expose the same portable outcome") {
            val validation: Outcome<Positive> = Positive.of(0)
            val decoding: Outcome<Int> = format.int.decode("3")

            (validation as Outcome.Failure).errors.single() shouldBeSameInstanceAs positiveError
            decoding shouldBe Outcome.Success(3)
        }
    })

private val positiveError = OutcomeError("Expected a positive value", location = "value")

private class Positive private constructor(
    override val get: Int
) : ValueType<Int, Positive> {
    companion object : SmartConstructor<Int, Positive>(::Positive, { if (it > 0) null else positiveError })
}
