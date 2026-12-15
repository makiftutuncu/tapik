package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.ByteArrayFormat
import dev.akif.tapik.Format
import dev.akif.tapik.StringFormat
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.decodeURLQueryComponent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.ApplicationRequest
import io.ktor.server.request.queryString
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.utils.io.exhausted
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

/**
 * Reports whether the request body is empty without buffering a nonempty body.
 *
 * Call it at most once, and only when the body will not be read afterwards.
 *
 * @receiver the current call.
 * @return `true` when the request carries no body bytes.
 */
suspend fun ApplicationCall.isTapikBodyEmpty(): Boolean = receiveChannel().exhausted()

/**
 * Returns every value of query parameter [name], comparing names case-sensitively.
 *
 * Ktor's own query parameters compare names case-insensitively, while tapik query names are case-sensitive. Names and
 * values are percent-decoded, and `+` decodes to a space.
 *
 * @receiver the current request.
 * @param name query parameter name on the wire.
 * @return the values in received order, or `null` when the parameter is absent.
 * @throws KtorServerException with `400 Bad Request` when the query string is not valid percent-encoding.
 */
fun ApplicationRequest.ktorQueryValues(name: String): List<String>? {
    val query = queryString()
    if (query.isEmpty()) return null
    return try {
        query
            .split('&')
            .filter(String::isNotEmpty)
            .mapNotNull { pair ->
                val key = pair.substringBefore('=').decodeURLQueryComponent(plusIsSpace = true)
                if (key == name) pair.substringAfter('=', "").decodeURLQueryComponent(plusIsSpace = true) else null
            }.ifEmpty { null }
    } catch (_: Exception) {
        ktorBadRequest("Query string is not valid percent-encoding")
    }
}

/**
 * Returns the request `Content-Type`, or throws `415 Unsupported Media Type` when it has more than one field value.
 *
 * @param headers request headers.
 * @param endpointId endpoint identifier included in the response message.
 * @return the only `Content-Type` value, or `null` when it is absent.
 * @throws KtorServerException with `415 Unsupported Media Type` when `Content-Type` repeats.
 */
fun ktorContentType(
    headers: Headers,
    endpointId: String
): String? {
    val values = headers.getAll(HttpHeaders.ContentType).orEmpty()
    if (values.size > 1) ktorUnsupportedMediaType(values.joinToString(", "), endpointId)
    return values.singleOrNull()
}

/**
 * Combines every `Accept` field value in received order.
 *
 * @param headers request headers.
 * @return the combined `Accept` value, or `null` when it is absent.
 */
fun ktorAccept(headers: Headers): String? = headers.getAll(HttpHeaders.Accept)?.ifEmpty { null }?.joinToString(", ")

/**
 * Requires a fixed request header to occur exactly once with exactly its encoded fixed value.
 *
 * @param values every received value of the header, if present.
 * @param expected the value the header format encodes from the fixed value.
 * @param endpointId endpoint identifier included in the response message.
 * @param name header name on the wire.
 * @throws KtorServerException with `400 Bad Request` when the header is absent, repeats, or differs from [expected].
 */
fun requireKtorFixedHeader(
    values: List<String>?,
    expected: String,
    endpointId: String,
    name: String
) {
    if (values.isNullOrEmpty()) ktorBadRequest("$endpointId header $name is required")
    if (values.singleOrNull() != expected) ktorBadRequest("$endpointId header $name does not match its fixed value")
}

/**
 * Joins remaining-path segments captured by a Ktor tailcard.
 *
 * Ktor decodes each captured segment, so an encoded `/` would otherwise read as a separator.
 *
 * @param segments captured segments in path order, if any.
 * @param endpointId endpoint identifier included in the response message.
 * @param name remaining-path variable name.
 * @return the segments joined with `/`, empty when nothing was captured.
 * @throws KtorServerException with `400 Bad Request` when a segment is empty or contains `/`.
 */
fun joinKtorRemainingPath(
    segments: List<String>?,
    endpointId: String,
    name: String
): String {
    val captured = segments.orEmpty()
    if (captured.any { segment -> segment.isEmpty() || '/' in segment }) {
        ktorBadRequest(
            "Cannot decode $endpointId path $name: a remaining path segment must not be empty or contain '/'"
        )
    }
    return captured.joinToString("/")
}
