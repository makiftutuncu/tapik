package dev.akif.tapik.common.format

import dev.akif.tapik.valuetypes.DecodeError
import dev.akif.tapik.valuetypes.DecodeResult
import dev.akif.tapik.valuetypes.RefinementException

/**
 * Runs [decode] and converts an exception into a decoding failure retaining its cause.
 *
 * When a [RefinementException] is the exception or one of its causes, its errors are returned unchanged.
 */
inline fun <Value : Any> decodeCatching(
    fallbackMessage: String,
    decode: () -> Value
): DecodeResult<Value> =
    try {
        DecodeResult.Success(decode())
    } catch (cause: Exception) {
        refinementFailure(cause) ?: DecodeResult.Failure(
            DecodeError(
                message = cause.message ?: fallbackMessage,
                cause = cause
            )
        )
    }

/** Returns the errors of a [RefinementException] in [exception]'s cause chain, or `null`. */
@PublishedApi
internal fun refinementFailure(exception: Throwable): DecodeResult.Failure? =
    generateSequence(exception) { current -> current.cause?.takeIf { cause -> cause !== current } }
        .take(MAX_CAUSE_DEPTH)
        .filterIsInstance<RefinementException>()
        .firstOrNull()
        ?.let { refinement -> DecodeResult.Failure(refinement.errors) }

private const val MAX_CAUSE_DEPTH = 32
