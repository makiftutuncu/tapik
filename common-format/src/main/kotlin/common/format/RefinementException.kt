package dev.akif.tapik.common.format

import dev.akif.tapik.DecodeError

/**
 * A raw value rejected by a refined type's [SmartConstructor].
 *
 * Format integrations throw it from inside their serialization libraries. [decodeCatching] finds it in the cause chain
 * and returns [errors] unchanged, so their locations and causes survive.
 *
 * @property errors the validation errors, in order.
 */
class RefinementException(
    val errors: List<DecodeError>
) : IllegalArgumentException(
        errors.joinToString(", ") { error -> error.message },
        errors.firstNotNullOfOrNull { error -> error.cause }
    )
