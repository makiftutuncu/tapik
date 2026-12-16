package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.MediaType
import dev.akif.tapik.common.server.needsVaryAccept
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText

/**
 * Responds with an encoded status, headers, and optional body.
 *
 * The body media type becomes the response `Content-Type`. A bodyless response may carry a declared `Content-Type`
 * header, which is applied to its empty content. A body adds `Accept` to `Vary` unless [headers] or values already on
 * the response cover it.
 *
 * @receiver the current call.
 * @param status HTTP status code.
 * @param headers encoded response headers.
 * @param body optional media type and encoded body bytes.
 */
suspend fun ApplicationCall.respondTapik(
    status: Int,
    headers: Map<String, List<String>>,
    body: Pair<MediaType, ByteArray>?
) {
    var declaredContentType: ContentType? = null
    headers.forEach { (name, values) ->
        if (name.equals(HttpHeaders.ContentType, ignoreCase = true)) {
            declaredContentType = values.lastOrNull()?.let(ContentType::parse)
        } else {
            values.forEach { value -> response.headers.append(name, value) }
        }
    }
    if (body != null && needsVaryAccept(response.headers.values(HttpHeaders.Vary))) {
        response.headers.append(HttpHeaders.Vary, HttpHeaders.Accept)
    }
    val contentType = body?.first?.let { mediaType -> ContentType.parse(mediaType.value) } ?: declaredContentType
    respondBytes(body?.second ?: ByteArray(0), contentType, HttpStatusCode.fromValue(status))
}

/**
 * Runs one generated route [block] and answers [KtorServerException] with its status and a `text/plain` message.
 *
 * Every other exception propagates to Ktor unchanged.
 *
 * @param call the current call.
 * @param block generated request handling.
 */
suspend fun handleTapikCall(
    call: ApplicationCall,
    block: suspend () -> Unit
) {
    try {
        block()
    } catch (exception: KtorServerException) {
        call.respondText(
            text = exception.message.orEmpty(),
            contentType = ContentType.Text.Plain,
            status = HttpStatusCode.fromValue(exception.status)
        )
    }
}
