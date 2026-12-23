package dev.akif.tapik

import dev.akif.tapik.outcome.Outcome
import dev.akif.tapik.outcome.OutcomeError
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class CorePortabilityTest {
    @Test
    fun definesAnApiAndValidatesValuesUsingCoreOnly() {
        val api =
            object : Api("Books") {
                val read by get(root / "books" / path.int("id"), tags = linkedSetOf("Books", "Read"))
            }

        assertEquals("Books", api.apiId)
        assertEquals(
            listOf("Books", "Read"),
            api.endpoints
                .single()
                .tags
                .toList()
        )
        assertEquals(Outcome.Success(7), format.int.decode("7"))
        val failure = assertIs<Outcome.Failure>(Positive.of(0))
        assertEquals(listOf(OutcomeError("Expected a positive value")), failure.errors)
    }

    @Test
    fun preservesDeclarationOrderAndSnapshotsMutableSchemas() {
        val names = mutableListOf("first", "second")
        val schema = EnumSchema(names)
        names.reverse()
        assertEquals(listOf("first", "second"), schema.values)
    }
}

private class Positive private constructor(
    override val get: Int
) : ValueType<Int, Positive> {
    companion object : SmartConstructor<Int, Positive>(
        constructor = ::Positive,
        validation = { if (it > 0) null else OutcomeError("Expected a positive value") }
    )
}
