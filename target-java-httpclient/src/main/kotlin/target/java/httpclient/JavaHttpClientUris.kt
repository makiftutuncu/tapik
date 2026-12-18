package dev.akif.tapik.target.java.httpclient

import dev.akif.tapik.PathSegment
import dev.akif.tapik.PathVariable
import dev.akif.tapik.RemainingPath
import dev.akif.tapik.Uri
import java.net.URI

/**
 * Resolves a request URI below [baseUri] while preserving already-encoded endpoint literals.
 *
 * The base URI's scheme, authority, path, and query are retained and its fragment is dropped. The endpoint path is
 * appended below the base path, and endpoint queries follow any base query in declaration order. Literal path segments
 * are used byte-for-byte. Path values, remaining-path segments, query names, and query values are raw data and are
 * percent-encoded once as UTF-8, keeping only RFC 3986 unreserved characters.
 *
 * @param baseUri absolute base URI of the called service.
 * @param uri endpoint URI definition, including ordered literal and variable segments.
 * @param pathValues raw format output by path-variable name; remaining paths use slash-separated segments.
 * @param queryValues raw format output by query name, with absent optional queries omitted.
 * @return the resolved request URI.
 * @throws NoSuchElementException when a path value is missing.
 * @throws IllegalArgumentException when [baseUri] is not absolute or a literal segment is not a valid URI path.
 */
fun javaHttpClientUri(
    baseUri: URI,
    uri: Uri<*, *>,
    pathValues: Map<String, String> = emptyMap(),
    queryValues: Map<String, List<String>> = emptyMap()
): URI {
    require(baseUri.isAbsolute && !baseUri.isOpaque) { "Base URI must be absolute and hierarchical, but was $baseUri" }
    val segments =
        uri.segments.flatMap { segment ->
            when (segment) {
                is PathSegment.Literal -> listOf(segment.value)
                is PathVariable<*> -> listOf(percentEncode(pathValues.getValue(segment.name)))
                is RemainingPath -> pathValues.getValue(segment.name).split('/').map(::percentEncode)
            }
        }
    val path = baseUri.rawPath.orEmpty().trimEnd('/') + segments.joinToString(separator = "/", prefix = "/")
    val queries =
        buildList {
            baseUri.rawQuery?.takeIf(String::isNotEmpty)?.let(::add)
            uri.queries.values.forEach { query ->
                queryValues[query.name]?.forEach { value ->
                    add(percentEncode(query.name) + "=" + percentEncode(value))
                }
            }
        }
    val resolved =
        buildString {
            append(baseUri.scheme).append(':')
            baseUri.rawAuthority?.let { authority -> append("//").append(authority) }
            append(path)
            if (queries.isNotEmpty()) append('?').append(queries.joinToString("&"))
        }
    return URI(resolved)
}

private fun percentEncode(value: String): String =
    buildString {
        value.encodeToByteArray().forEach { byte ->
            val char = (byte.toInt() and 0xFF).toChar()
            if (char.isUnreserved()) {
                append(char)
            } else {
                append('%').append(HEX[(byte.toInt() shr 4) and 0x0F]).append(HEX[byte.toInt() and 0x0F])
            }
        }
    }

private fun Char.isUnreserved(): Boolean =
    this in 'A'..'Z' ||
        this in 'a'..'z' ||
        this in '0'..'9' ||
        this == '-' ||
        this == '.' ||
        this == '_' ||
        this == '~'

private const val HEX: String = "0123456789ABCDEF"
