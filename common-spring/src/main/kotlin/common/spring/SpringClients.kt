package dev.akif.tapik.common.spring

import dev.akif.tapik.MediaType
import dev.akif.tapik.PathSegment
import dev.akif.tapik.PathVariable
import dev.akif.tapik.RemainingPath
import dev.akif.tapik.Uri
import org.springframework.web.util.UriBuilder
import org.springframework.web.util.UriComponentsBuilder
import org.springframework.web.util.UriUtils
import java.net.URI
import java.nio.charset.StandardCharsets.UTF_8

/**
 * Resolves a generated Spring client's request URI while preserving already-encoded endpoint literals.
 *
 * The [builder]'s base URI is resolved first; its path, query, and fragment are retained while the endpoint path and
 * queries are appended. Literal path segments are used byte-for-byte. Path values, remaining-path segments, query
 * names, and query values are raw data and are percent-encoded once with UTF-8, including reserved characters.
 *
 * @param builder the client's configured builder, used to resolve the base URI.
 * @param uri endpoint URI definition, including ordered literal and variable segments.
 * @param pathValues raw format output by path-variable name; remaining paths use slash-separated segments.
 * @param queryValues raw format output by query name, with absent optional queries omitted.
 * @return the resolved request URI.
 * @throws NoSuchElementException when a path value is missing.
 * @throws IllegalArgumentException when an already-encoded component is invalid.
 */
fun springClientUri(
    builder: UriBuilder,
    uri: Uri<*, *>,
    pathValues: Map<String, String> = emptyMap(),
    queryValues: Map<String, List<String>> = emptyMap()
): URI {
    val segments =
        uri.segments.flatMap { segment ->
            when (segment) {
                is PathSegment.Literal -> listOf(segment.value)
                is PathVariable<*> -> listOf(UriUtils.encode(pathValues.getValue(segment.name), UTF_8))
                is RemainingPath -> pathValues.getValue(segment.name).split('/').map { UriUtils.encode(it, UTF_8) }
            }
        }
    val resolved =
        UriComponentsBuilder
            .fromUri(builder.build())
            .path(segments.joinToString(separator = "/", prefix = "/"))
    uri.queries.values.forEach { query ->
        queryValues[query.name]?.let { values ->
            resolved.queryParam(
                UriUtils.encode(query.name, UTF_8),
                *values.map { UriUtils.encode(it, UTF_8) }.toTypedArray()
            )
        }
    }
    return resolved.build(true).toUri()
}

/**
 * Validates a received response's body framing and selects the compatible declared body media type.
 *
 * Declared media types are considered in order with Spring's media-type compatibility, so parameters such as a charset
 * do not prevent a match. `null` is returned only when [allowsNoBody] is true and the response has neither a media type
 * nor bytes. More than one `Content-Type` field value is ambiguous and never conforms.
 *
 * @param contentTypes every received `Content-Type` field value.
 * @param actual parsed received media type, when present.
 * @param bodyIsEmpty whether the received body has no bytes.
 * @param offered declared body media types, in declaration order.
 * @param allowsNoBody whether the output declares `noBody`.
 * @param endpointId endpoint identifier included in an error message.
 * @param declaresContentType whether a bodyless output declares `Content-Type` as a header, which is then accepted on
 * empty bytes and checked as an ordinary header.
 * @return the first compatible declared media type, or `null` for an allowed bodyless response.
 * @throws IllegalStateException when the response does not conform to the declared body alternatives.
 */
fun selectSpringClientResponseMediaType(
    contentTypes: List<String>,
    actual: MediaType?,
    bodyIsEmpty: Boolean,
    offered: List<MediaType>,
    allowsNoBody: Boolean,
    endpointId: String,
    declaresContentType: Boolean = false
): MediaType? {
    check(contentTypes.size <= 1) { "Response from $endpointId has ambiguous Content-Type values $contentTypes" }
    if (actual == null) {
        check(bodyIsEmpty) { "Response body for $endpointId is missing Content-Type" }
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
    if (offered.isEmpty() && declaresContentType && bodyIsEmpty) return null

    check(offered.isNotEmpty()) {
        "Unexpected response media type $actual for bodyless response from $endpointId"
    }
    error("Unexpected response media type $actual for $endpointId, expected one of ${offered.rendered()}")
}

private fun List<MediaType>.rendered(): String = joinToString(prefix = "[", postfix = "]")
