package dev.akif.tapik.common.format

import dev.akif.tapik.outcome.Outcome
import dev.akif.tapik.outcome.OutcomeError
import dev.akif.tapik.valuetypes.RefinementException

/**
 * Runs [decode] and converts an exception into a decoding failure retaining its cause.
 *
 * When a [RefinementException] is the exception or one of its causes, its errors are returned unchanged.
 */
inline fun <Value : Any> decodeCatching(
    fallbackMessage: String,
    decode: () -> Value
): Outcome<Value> =
    try {
        Outcome.Success(decode())
    } catch (cause: Exception) {
        refinementFailure(cause) ?: Outcome.Failure(
            OutcomeError(
                message = cause.message ?: fallbackMessage,
                cause = cause
            )
        )
    }

/** Returns the errors of a [RefinementException] in [exception]'s cause chain, or `null`. */
@PublishedApi
internal fun refinementFailure(exception: Throwable): Outcome.Failure? =
    generateSequence(exception) { current -> current.cause?.takeIf { cause -> cause !== current } }
        .take(MAX_CAUSE_DEPTH)
        .filterIsInstance<RefinementException>()
        .firstOrNull()
        ?.let { refinement -> Outcome.Failure(refinement.errors) }

private const val MAX_CAUSE_DEPTH = 32
