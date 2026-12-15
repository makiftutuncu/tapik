package dev.akif.tapik.target.ktor.client

import dev.akif.tapik.MediaType
import dev.akif.tapik.Method
import dev.akif.tapik.PathSegment
import dev.akif.tapik.PathVariable
import dev.akif.tapik.RemainingPath
import dev.akif.tapik.Status
import dev.akif.tapik.Uri
import io.ktor.client.HttpClient
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.appendEncodedPathSegments
import io.ktor.http.appendPathSegments
import io.ktor.http.content.ByteArrayContent
import io.ktor.util.toMap

/**
 * Sends one encoded tapik request and captures the complete response without interpreting endpoint outputs.
 *
 * The URL is relative, so the client's default request supplies the base URL. Literal path segments are sent as they
 * are, while path, remaining-path, and query values are percent-encoded once. `expectSuccess` is disabled so error
 * statuses are returned rather than thrown.
 *
 * @receiver caller-owned client whose engine, plugins, and base URL are used.
 * @param method HTTP method to send.
 * @param uri endpoint URI definition, including ordered literal and variable segments.
 * @param pathValues raw format output by path-variable name; remaining paths use slash-separated segments.
 * @param queryValues raw format output by query name, with absent optional queries omitted.
 * @param headers encoded request headers. A `Content-Type` header is applied to empty content when [body] is `null`.
 * @param body optional media type and encoded body bytes.
 * @return the received status, headers, and body bytes.
 * @throws NoSuchElementException when a path value is missing.
 */
suspend fun HttpClient.exchangeTapik(
    method: Method,
    uri: Uri<*, *>,
    pathValues: Map<String, String> = emptyMap(),
    queryValues: Map<String, List<String>> = emptyMap(),
    headers: Map<String, List<String>> = emptyMap(),
    body: Pair<MediaType, ByteArray>? = null
): KtorClientResponse {
    val response =
        request {
            this.method = HttpMethod.parse(method.name)
            expectSuccess = false
            url {
                uri.segments.forEach { segment ->
                    when (segment) {
                        is PathSegment.Literal -> appendEncodedPathSegments(segment.value)
                        is PathVariable<*> ->
                            appendPathSegments(listOf(pathValues.getValue(segment.name)), encodeSlash = true)
                        is RemainingPath ->
                            appendPathSegments(pathValues.getValue(segment.name).split('/'), encodeSlash = true)
                    }
                }
                uri.queries.values.forEach { query ->
                    queryValues[query.name]?.let { values -> parameters.appendAll(query.name, values) }
                }
            }
            var declaredContentType: ContentType? = null
            headers.forEach { (name, values) ->
                if (name.equals(HttpHeaders.ContentType, ignoreCase = true)) {
                    declaredContentType = values.lastOrNull()?.let(ContentType::parse)
                } else {
                    values.forEach { value -> this.headers.append(name, value) }
                }
            }
            val contentType = body?.first?.let { mediaType -> ContentType.parse(mediaType.value) }
            when {
                body != null && contentType != null -> setBody(ByteArrayContent(body.second, contentType))
                declaredContentType != null -> setBody(ByteArrayContent(ByteArray(0), declaredContentType))
            }
        }
    return KtorClientResponse(
        status = Status(response.status.value),
        headers = response.headers.toMap(),
        body = response.bodyAsBytes()
    )
}
