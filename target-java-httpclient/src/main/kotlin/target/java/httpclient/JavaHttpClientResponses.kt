package dev.akif.tapik.target.java.httpclient

import dev.akif.tapik.ByteArrayFormat
import dev.akif.tapik.MediaType
import dev.akif.tapik.StringFormat
import dev.akif.tapik.common.server.matchesRequestMediaType
import dev.akif.tapik.valuetypes.DecodeResult

/**
 * Validates response body framing and selects the compatible declared media type.
 *
 * Declared media types are considered in order with tapik's shared media-type compatibility rule, so parameters such
 * as a charset do not prevent a match. `null` is returned only when [allowsNoBody] is true and [response] contains
 * neither a `Content-Type` nor bytes. More than one `Content-Type` field value is ambiguous and never conforms.
 *
 * @param response received response.
 * @param offered declared body media types, in declaration order.
 * @param allowsNoBody whether the output declares `noBody`.
 * @param endpointId endpoint identifier included in an error message.
 * @param declaresContentType whether a bodyless output declares `Content-Type` as a header, which is then accepted on
 * empty bytes and checked as an ordinary header.
 * @return the first compatible declared media type, or `null` for an allowed bodyless response.
 * @throws UnexpectedResponseException when the response does not conform to the declared body alternatives.
 */
fun selectResponseBodyMediaType(
    response: JavaHttpClientResponse,
    offered: List<MediaType>,
    allowsNoBody: Boolean,
    endpointId: String,
    declaresContentType: Boolean = false
): MediaType? {
    val contentTypes = response.headerValues("Content-Type")
    if (contentTypes.size > 1) {
        unexpected(response, endpointId, "Response from $endpointId has ambiguous Content-Type values $contentTypes")
    }
    val actual = contentTypes.firstOrNull()
    if (actual == null) {
        if (!response.hasEmptyBody()) {
            unexpected(
                response,
                endpointId,
                "Response body for $endpointId is missing Content-Type"
            )
        }
        if (!allowsNoBody) {
            unexpected(
                response,
                endpointId,
                "Response from $endpointId is missing Content-Type; expected one of ${offered.rendered()}"
            )
        }
        return null
    }
    offered.firstOrNull { declared -> matchesRequestMediaType(actual, declared) }?.let { selected -> return selected }
    if (offered.isEmpty() && declaresContentType && response.hasEmptyBody()) return null
    if (offered.isEmpty()) {
        unexpected(
            response,
            endpointId,
            "Unexpected response media type $actual for bodyless response from $endpointId"
        )
    }
    unexpected(
        response,
        endpointId,
        "Unexpected response media type $actual for $endpointId, expected one of ${offered.rendered()}"
    )
}

/**
 * Decodes the body of [response] with [format].
 *
 * @param format format of the selected body representation.
 * @param response received response.
 * @param endpointId endpoint identifier included in an error message.
 * @return the decoded body value.
 * @throws UnexpectedResponseException when [format] returns a decoding failure. Exceptions thrown by the decoder
 * propagate unchanged.
 */
fun <Value : Any> decodeResponseBody(
    format: ByteArrayFormat<Value>,
    response: JavaHttpClientResponse,
    endpointId: String
): Value = decoded(format.decode(response.body), response, endpointId, "body")

/**
 * Decodes the first value of the required response header [name], compared case-insensitively.
 *
 * @param format format of the header.
 * @param response received response.
 * @param name header name.
 * @param endpointId endpoint identifier included in an error message.
 * @return the decoded header value.
 * @throws UnexpectedResponseException when the header is missing or [format] returns a decoding failure.
 */
fun <Value : Any> decodeRequiredResponseHeader(
    format: StringFormat<Value>,
    response: JavaHttpClientResponse,
    name: String,
    endpointId: String
): Value =
    decodeOptionalResponseHeader(format, response, name, endpointId)
        ?: unexpected(response, endpointId, "Missing response header $name for $endpointId")

/**
 * Decodes the first value of the response header [name], compared case-insensitively, when present.
 *
 * @param format format of the header.
 * @param response received response.
 * @param name header name.
 * @param endpointId endpoint identifier included in an error message.
 * @return the decoded header value, or `null` when the header is absent.
 * @throws UnexpectedResponseException when [format] returns a decoding failure.
 */
fun <Value : Any> decodeOptionalResponseHeader(
    format: StringFormat<Value>,
    response: JavaHttpClientResponse,
    name: String,
    endpointId: String
): Value? =
    response.headerValues(name).firstOrNull()?.let { value ->
        decoded(format.decode(value), response, endpointId, "header $name")
    }

/**
 * Requires [response] to contain exactly one [name] header equal to the encoded [expected] value.
 *
 * @param response received response.
 * @param name header name, compared case-insensitively.
 * @param format format used to encode [expected].
 * @param expected fixed header value.
 * @param endpointId endpoint identifier included in an error message.
 * @throws UnexpectedResponseException when the header is missing, repeated, or has a different value.
 */
fun <Value : Any> requireFixedResponseHeader(
    response: JavaHttpClientResponse,
    name: String,
    format: StringFormat<Value>,
    expected: Value,
    endpointId: String
) {
    val actual = response.headerValues(name)
    val encoded = format.encode(expected)
    if (actual != listOf(encoded)) {
        unexpected(
            response,
            endpointId,
            "Unexpected fixed response header $name for $endpointId: expected exactly [$encoded], got $actual"
        )
    }
}

/**
 * Rejects a response whose status matches no declared output.
 *
 * @param response received response.
 * @param endpointId endpoint identifier included in the error message.
 * @throws UnexpectedResponseException always.
 */
fun unexpectedStatus(
    response: JavaHttpClientResponse,
    endpointId: String
): Nothing = unexpected(response, endpointId, "Unexpected status ${response.status.code} for $endpointId")

private fun <Value : Any> decoded(
    result: DecodeResult<Value>,
    response: JavaHttpClientResponse,
    endpointId: String,
    location: String
): Value =
    when (result) {
        is DecodeResult.Success -> result.value
        is DecodeResult.Failure ->
            unexpected(
                response,
                endpointId,
                "Cannot decode response $location for $endpointId: " + result.errors.joinToString { it.message }
            )
    }

private fun unexpected(
    response: JavaHttpClientResponse,
    endpointId: String,
    message: String
): Nothing = throw UnexpectedResponseException(endpointId, response, message)

private fun List<MediaType>.rendered(): String = joinToString(prefix = "[", postfix = "]")
