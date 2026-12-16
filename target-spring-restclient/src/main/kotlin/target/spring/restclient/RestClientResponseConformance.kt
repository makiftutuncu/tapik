package dev.akif.tapik.target.spring.restclient

import dev.akif.tapik.MediaType
import dev.akif.tapik.common.spring.toSpringMediaType

/**
 * Validates response body framing and selects the compatible declared media type.
 *
 * Declared media types are considered in order. `null` is returned only when [allowsNoBody] is true and [response]
 * contains neither a media type nor bytes. More than one `Content-Type` field value is ambiguous and never conforms.
 *
 * @param response raw response to inspect.
 * @param offered declared body media types, in preference order.
 * @param allowsNoBody whether the endpoint accepts a response without a body.
 * @param endpointId endpoint identifier included in an error message.
 * @param declaresContentType whether a bodyless output declares `Content-Type` as a header, which is then accepted on
 * empty bytes and checked as an ordinary header.
 * @return the first compatible declared media type, or `null` for an allowed bodyless response.
 * @throws IllegalStateException when the response does not conform to the declared body alternatives.
 */
fun selectResponseBodyMediaType(
    response: RestClientResponse,
    offered: List<MediaType>,
    allowsNoBody: Boolean,
    endpointId: String,
    declaresContentType: Boolean = false
): MediaType? {
    val contentTypes =
        response.headers
            .filterKeys { name -> name.equals("Content-Type", ignoreCase = true) }
            .values
            .flatten()
    check(contentTypes.size <= 1) { "Response from $endpointId has ambiguous Content-Type values $contentTypes" }
    val actual = response.mediaType
    if (actual == null) {
        check(response.body.isEmpty()) { "Response body for $endpointId is missing Content-Type" }
        check(allowsNoBody) {
            "Response from $endpointId is missing Content-Type; expected one of ${offered.rendered()}"
        }
        return null
    }

    val selected =
        offered.firstOrNull { declared ->
            actual.toSpringMediaType().isCompatibleWith(declared.toSpringMediaType())
        }
    if (selected != null) return selected
    if (offered.isEmpty() && declaresContentType && response.body.isEmpty()) return null

    check(offered.isNotEmpty()) {
        "Unexpected response media type $actual for bodyless response from $endpointId"
    }
    error("Unexpected response media type $actual for $endpointId, expected one of ${offered.rendered()}")
}

private fun List<MediaType>.rendered(): String = joinToString(prefix = "[", postfix = "]")
