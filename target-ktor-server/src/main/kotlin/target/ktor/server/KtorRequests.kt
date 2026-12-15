package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.ByteArrayFormat
import dev.akif.tapik.Format
import dev.akif.tapik.StringFormat
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import dev.akif.tapik.common.server.decodeRequest as sharedDecodeRequest

/**
 * Decodes one raw string request value.
 *
 * @param format format for the request value.
 * @param raw encoded request value.
 * @param location human-readable request location included in an error message.
 * @return the decoded value.
 * @throws KtorServerException with `400 Bad Request` when [format] returns a decoding failure. Exceptions thrown by
 * the format decoder propagate unchanged.
 */
fun <Value : Any> decodeRequest(
    format: StringFormat<Value>,
    raw: String,
    location: String
): Value = sharedDecodeRequest(format, raw, location, ::ktorBadRequest)

/**
 * Decodes repeated raw string request values.
 *
 * @param format format for the repeated request value.
 * @param raw encoded request values in received order.
 * @param location human-readable request location included in an error message.
 * @return the decoded value.
 * @throws KtorServerException with `400 Bad Request` when [format] returns a decoding failure. Exceptions thrown by
 * the format decoder propagate unchanged.
 */
fun <Value : Any> decodeRequest(
    format: Format<Value, List<String>>,
    raw: List<String>,
    location: String
): Value = sharedDecodeRequest(format, raw, location, ::ktorBadRequest)

/**
 * Decodes one raw request body.
 *
 * @param format format for the request body.
 * @param raw encoded request body.
 * @param location human-readable request location included in an error message.
 * @return the decoded value.
 * @throws KtorServerException with `400 Bad Request` when [format] returns a decoding failure. Exceptions thrown by
 * the format decoder propagate unchanged.
 */
fun <Value : Any> decodeRequest(
    format: ByteArrayFormat<Value>,
    raw: ByteArray,
    location: String
): Value = sharedDecodeRequest(format, raw, location, ::ktorBadRequest)

/**
 * Returns [value], or throws `400 Bad Request` naming a missing required input.
 *
 * @param value raw input value, if present.
 * @param endpointId endpoint identifier included in the response message.
 * @param kind input kind, such as `path`, `query`, or `header`.
 * @param name input name on the wire.
 * @return [value] when present.
 * @throws KtorServerException with `400 Bad Request` when [value] is `null`.
 */
fun <Value : Any> requireKtorInput(
    value: Value?,
    endpointId: String,
    kind: String,
    name: String
): Value = value ?: ktorBadRequest("$endpointId $kind $name is required")

/**
 * Reads the raw request body bytes without Ktor content conversion.
 *
 * @receiver the current call.
 * @return the received bytes, empty when the request has no body.
 */
suspend fun ApplicationCall.receiveTapikBody(): ByteArray = receive<ByteArray>()
