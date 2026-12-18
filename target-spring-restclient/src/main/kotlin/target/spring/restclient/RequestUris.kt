package dev.akif.tapik.target.spring.restclient

import dev.akif.tapik.Uri
import dev.akif.tapik.common.spring.springClientUri
import org.springframework.web.util.UriBuilder
import java.net.URI

/**
 * Resolves a request URI while preserving already-encoded endpoint literals.
 *
 * @param builder the client's configured builder, used to resolve the base URI.
 * @param uri endpoint URI definition, including ordered literal and variable segments.
 * @param pathValues raw format output by path-variable name; remaining paths use slash-separated segments.
 * @param queryValues raw format output by query name, with absent optional queries omitted.
 * @return the base URI with the endpoint path and queries appended, encoding parameter data once with UTF-8.
 * @throws NoSuchElementException when a path value is missing.
 * @throws IllegalArgumentException when an already-encoded component is invalid.
 */
fun restClientUri(
    builder: UriBuilder,
    uri: Uri<*, *>,
    pathValues: Map<String, String> = emptyMap(),
    queryValues: Map<String, List<String>> = emptyMap()
): URI = springClientUri(builder, uri, pathValues, queryValues)
