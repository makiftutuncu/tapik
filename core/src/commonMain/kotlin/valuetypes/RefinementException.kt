package dev.akif.tapik.valuetypes

import dev.akif.tapik.outcome.OutcomeError

/**
 * A raw value rejected by a refined type's [SmartConstructor].
 *
 * Format integrations use this exception to preserve [errors] when a serialization library wraps the failure.
 *
 * @property errors the validation errors, in order.
 */
class RefinementException(
    val errors: List<OutcomeError>
) : IllegalArgumentException(
        errors.joinToString(", ") { error -> error.message },
        errors.firstNotNullOfOrNull { error -> error.cause }
    )
