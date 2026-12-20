package dev.akif.tapik.common.format

import dev.akif.tapik.DecodeError
import dev.akif.tapik.DecodeResult

/**
 * Validating constructor of the refined [ValueType] [Self], intended as [Self]'s companion object.
 *
 * Format integrations decode a refined value by decoding a [Raw] value and passing it to [of]. The [DecodeError] that
 * [validation] returns reaches the caller unchanged, including its message, location, and cause.
 *
 * Declare every constructor of [Self] private and pass it as [constructor], so this smart constructor is the only way to
 * create a [Self] and validation cannot be bypassed. Format integrations reject refined types with non-private
 * constructors.
 *
 * It uses no reflection, so it is independent of the JVM.
 *
 * @param Raw underlying value type.
 * @param Self refined type constructed from a valid [Raw] value.
 * @param constructor creates [Self] from a raw value that passed validation.
 * @param validation returns why a raw value is invalid, or `null` when it is valid.
 */
abstract class SmartConstructor<Raw : Any, out Self : ValueType<Raw, Self>>(
    private val constructor: (Raw) -> Self,
    private val validation: (Raw) -> DecodeError? = { null }
) {
    /**
     * Validates [rawValue] and constructs the refined value.
     *
     * @param rawValue raw value to refine.
     * @return the refined value, or a failure carrying the error returned by validation.
     */
    fun of(rawValue: Raw): DecodeResult<Self> =
        when (val error = validation(rawValue)) {
            null -> DecodeResult.Success(constructor(rawValue))
            else -> DecodeResult.Failure(error)
        }

    /**
     * Validates [rawValue] and constructs the refined value.
     *
     * @param rawValue raw value to refine.
     * @return the refined value, or `null` when [rawValue] is invalid.
     */
    fun orNull(rawValue: Raw): Self? =
        when (val result = of(rawValue)) {
            is DecodeResult.Failure -> null
            is DecodeResult.Success -> result.value
        }

    /**
     * Validates [rawValue] and constructs the refined value.
     *
     * @param rawValue raw value to refine.
     * @return the refined value.
     * @throws RefinementException carrying the validation error when [rawValue] is invalid.
     */
    fun orThrow(rawValue: Raw): Self =
        when (val result = of(rawValue)) {
            is DecodeResult.Failure -> throw RefinementException(result.errors)
            is DecodeResult.Success -> result.value
        }
}
