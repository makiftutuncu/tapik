package dev.akif.tapik.common.server

import dev.akif.tapik.MediaType

/**
 * Returns whether a request [contentType] is compatible with the declared body media type [expected].
 *
 * Compatibility ignores parameters and honors `*` and `*+suffix` wildcards on either side. A missing, invalid, or
 * multi-valued content type, or one whose `charset` the JVM does not support, matches nothing.
 *
 * @param contentType received `Content-Type` header value, if present.
 * @param expected declared request body media type.
 * @return `true` when both media types are compatible.
 */
fun matchesRequestMediaType(
    contentType: String?,
    expected: MediaType
): Boolean {
    val actual = contentType?.let(MediaRange::parse) ?: return false
    val declared = MediaRange.parse(expected.value) ?: return false
    return actual.isCompatibleWith(declared)
}

/**
 * Selects one of the [offered] response representations for an HTTP [accept] value.
 *
 * The most specific range accepting a representation determines its effective quality, and a quality of zero excludes
 * it. Representations are then ordered by quality, effective-range specificity, and declaration order. A missing or
 * blank [accept] selects the first representation. Parameter names and charset values compare case-insensitively;
 * other values remain case-sensitive after double-quoted values and quoted-pair escapes are decoded. Every non-quality
 * parameter on an accepting range must be present on the offered representation with a matching value. A
 * representation whose `charset` the JVM does not support is never selected through negotiation.
 *
 * @param accept request `Accept` header, if present.
 * @param offered response media types in endpoint declaration order.
 * @return the selected representation, or `null` when none is acceptable or [accept] is invalid.
 */
fun selectResponseMediaType(
    accept: String?,
    offered: List<MediaType>
): MediaType? {
    if (offered.isEmpty()) return null
    if (accept.isNullOrBlank()) return offered.first()

    val requested = MediaRange.parseAll(accept) ?: return null
    val candidates =
        offered.mapIndexedNotNull { index, mediaType ->
            val representation = MediaRange.parse(mediaType.value) ?: return@mapIndexedNotNull null
            val range = requested.effectiveRange(representation) ?: return@mapIndexedNotNull null
            if (range.mediaRange.quality <= 0.0) return@mapIndexedNotNull null
            ResponseCandidate(mediaType, index, range)
        }

    return candidates.maxWithOrNull(RESPONSE_CANDIDATE_COMPARATOR)?.mediaType
}

/**
 * Returns whether a response whose body representation was selected by [selectResponseMediaType] must add `Accept`
 * to `Vary`.
 *
 * Each of [vary] is split on commas and its elements are trimmed; `Accept` is already covered when an element equals
 * `Accept`, compared case-insensitively, or `*`.
 *
 * @param vary every `Vary` field value already on the response, in any order.
 * @return `true` when the response must append `Accept` to `Vary`.
 */
fun needsVaryAccept(vary: List<String>): Boolean =
    vary.flatMap { value -> value.split(',') }.map(String::trim).none { element ->
        element == "*" || element.equals(ACCEPT_HEADER, ignoreCase = true)
    }

private class AcceptedRange(
    val mediaRange: MediaRange,
    val index: Int
) {
    val specificity: Int =
        when {
            mediaRange.isWildcardType -> 0
            mediaRange.isWildcardSubtype -> 1
            else -> 2
        }

    val parameterCount: Int = mediaRange.representationParameterNames.size
}

private class ResponseCandidate(
    val mediaType: MediaType,
    val index: Int,
    val range: AcceptedRange
)

private fun List<MediaRange>.effectiveRange(offered: MediaRange): AcceptedRange? =
    withIndex()
        .mapNotNull { (index, requested) ->
            AcceptedRange(requested, index).takeIf { requested.accepts(offered) }
        }.maxWithOrNull(ACCEPTED_RANGE_COMPARATOR)

private fun MediaRange.accepts(offered: MediaRange): Boolean =
    isCompatibleWith(offered) &&
        representationParameterNames.all { name ->
            val offeredValue = offered.parameterValue(name) ?: return@all false
            parameterValue(name).equals(offeredValue, ignoreCase = name == CHARSET_PARAMETER)
        }

private val ACCEPTED_RANGE_COMPARATOR: Comparator<AcceptedRange> =
    compareBy<AcceptedRange> { it.specificity }
        .thenBy { it.parameterCount }
        .thenBy { -it.index }

private val RESPONSE_CANDIDATE_COMPARATOR: Comparator<ResponseCandidate> =
    compareBy<ResponseCandidate> { it.range.mediaRange.quality }
        .thenBy { it.range.specificity }
        .thenBy { it.range.parameterCount }
        .thenBy { -it.index }

private const val ACCEPT_HEADER: String = "Accept"
