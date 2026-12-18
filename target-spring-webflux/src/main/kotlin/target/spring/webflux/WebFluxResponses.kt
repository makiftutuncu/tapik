package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.MediaType
import dev.akif.tapik.common.server.needsVaryAccept
import dev.akif.tapik.common.spring.toSpringMediaType
import org.springframework.http.HttpHeaders
import org.springframework.http.ResponseEntity

/**
 * Builds a Spring response from an encoded status, headers, and optional body.
 *
 * The body media type becomes the response `Content-Type`, and a body adds `Accept` to `Vary` unless [headers] already
 * cover it. A missing body leaves both unset.
 *
 * @param status HTTP status code.
 * @param headers encoded response headers.
 * @param body optional media type and encoded body bytes.
 * @return the Spring response with the supplied status, headers, and body.
 */
fun webFluxResponse(
    status: Int,
    headers: Map<String, List<String>>,
    body: Pair<MediaType, ByteArray>?
): ResponseEntity<ByteArray> {
    val springHeaders = HttpHeaders()
    headers.forEach { (name, values) -> springHeaders.addAll(name, values) }
    body?.let { (mediaType, _) ->
        springHeaders.contentType = mediaType.toSpringMediaType()
        if (needsVaryAccept(springHeaders.getOrEmpty(HttpHeaders.VARY))) springHeaders.add(HttpHeaders.VARY, "Accept")
    }
    return ResponseEntity(body?.second, springHeaders, status)
}
