package dev.akif.tapik.common.format

import dev.akif.tapik.valuetypes.DecodeError
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType

/** Test fixture: an [Int] greater than zero. */
@JvmInline
value class PositiveInteger private constructor(
    override val get: Int
) : ValueType<Int, PositiveInteger> {
    companion object : SmartConstructor<Int, PositiveInteger>(
        constructor = ::PositiveInteger,
        validation = { raw ->
            if (raw > 0) null else DecodeError("Invalid PositiveInteger value '$raw': must be greater than zero")
        }
    )
}
