package dev.akif.tapik.target.ktor.server

/**
 * A request error that generated Ktor routes answer with [status] and a `text/plain` [message].
 *
 * Generated routes translate only this exception into a response, so application `StatusPages` handlers still observe
 * every other exception.
 *
 * @property status HTTP status code of the error response.
 */
class KtorServerException(
    val status: Int,
    message: String
) : RuntimeException(message)

/**
 * Throws the exception that produces `400 Bad Request`.
 *
 * @param message response message.
 * @throws KtorServerException always.
 */
fun ktorBadRequest(message: String): Nothing = throw KtorServerException(400, message)

/**
 * Throws the exception that produces `415 Unsupported Media Type`.
 *
 * @param actual received request `Content-Type`, when present.
 * @param endpointId endpoint identifier included in the response message.
 * @throws KtorServerException always.
 */
fun ktorUnsupportedMediaType(
    actual: String?,
    endpointId: String
): Nothing = throw KtorServerException(415, "Unsupported Content-Type $actual for $endpointId")

/**
 * Throws the exception that produces `406 Not Acceptable`.
 *
 * @param accept received `Accept` header, when present.
 * @param endpointId endpoint identifier included in the response message.
 * @throws KtorServerException always.
 */
fun ktorNotAcceptable(
    accept: String?,
    endpointId: String
): Nothing = throw KtorServerException(406, "No response body matches Accept $accept for $endpointId")
