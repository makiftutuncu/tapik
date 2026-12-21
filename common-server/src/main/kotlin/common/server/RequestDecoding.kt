package dev.akif.tapik.common.server

import dev.akif.tapik.ByteArrayFormat
import dev.akif.tapik.Format
import dev.akif.tapik.StringFormat
import dev.akif.tapik.valuetypes.DecodeResult

/**
 * Decodes one raw string request value.
 *
 * @param format format for the request value.
 * @param raw encoded request value.
 * @param location human-readable request location included in a failure message.
 * @param fail raises the server target's bad-request error with a failure message.
 * @return the decoded value.
 * @throws Throwable whatever [fail] throws when [format] returns a decoding failure. Exceptions thrown by the format
 * decoder propagate unchanged.
 */
fun <Value : Any> decodeRequest(
    format: StringFormat<Value>,
    raw: String,
    location: String,
    fail: (String) -> Nothing
): Value = format.decode(raw).valueOr(location, fail)

/**
 * Decodes repeated raw string request values.
 *
 * @param format format for the repeated request value.
 * @param raw encoded request values in received order.
 * @param location human-readable request location included in a failure message.
 * @param fail raises the server target's bad-request error with a failure message.
 * @return the decoded value.
 * @throws Throwable whatever [fail] throws when [format] returns a decoding failure. Exceptions thrown by the format
 * decoder propagate unchanged.
 */
fun <Value : Any> decodeRequest(
    format: Format<Value, List<String>>,
    raw: List<String>,
    location: String,
    fail: (String) -> Nothing
): Value = format.decode(raw).valueOr(location, fail)

/**
 * Decodes one raw request body.
 *
 * @param format format for the request body.
 * @param raw encoded request body.
 * @param location human-readable request location included in a failure message.
 * @param fail raises the server target's bad-request error with a failure message.
 * @return the decoded value.
 * @throws Throwable whatever [fail] throws when [format] returns a decoding failure. Exceptions thrown by the format
 * decoder propagate unchanged.
 */
fun <Value : Any> decodeRequest(
    format: ByteArrayFormat<Value>,
    raw: ByteArray,
    location: String,
    fail: (String) -> Nothing
): Value = format.decode(raw).valueOr(location, fail)

private fun <Value : Any> DecodeResult<Value>.valueOr(
    location: String,
    fail: (String) -> Nothing
): Value =
    when (this) {
        is DecodeResult.Success -> value
        is DecodeResult.Failure -> fail("Cannot decode $location: " + errors.joinToString { it.message })
    }
