package dev.akif.tapik.target.java.httpclient

import dev.akif.tapik.MediaType
import dev.akif.tapik.Method
import dev.akif.tapik.Status
import dev.akif.tapik.Uri
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

/**
 * Sends encoded tapik requests with the JDK's [HttpClient] without interpreting endpoint outputs.
 *
 * The caller owns [client], including its executor, timeouts, redirect and proxy policy, authentication, TLS
 * configuration, and lifetime; tapik never creates or closes it.
 *
 * @property client caller-owned client used to send every request.
 * @property baseUri absolute base URI below which endpoint paths are resolved.
 * @property customizeRequest called with every request builder after tapik has set the method, URI, endpoint headers,
 * and body, for example to add authorization headers or a per-request timeout.
 */
class JavaHttpClientTransport(
    /** Caller-owned client used to send every request. */
    val client: HttpClient,
    /** Absolute base URI below which endpoint paths are resolved. */
    val baseUri: URI,
    /** Called with every request builder after tapik has set the method, URI, endpoint headers, and body. */
    val customizeRequest: (HttpRequest.Builder) -> Unit = {}
) {
    init {
        require(
            baseUri.isAbsolute && !baseUri.isOpaque
        ) { "Base URI must be absolute and hierarchical, but was $baseUri" }
    }

    /**
     * Sends one encoded request and reads the complete response.
     *
     * @param method HTTP method to send.
     * @param uri endpoint URI definition, including ordered literal and variable segments.
     * @param pathValues raw format output by path-variable name; remaining paths use slash-separated segments.
     * @param queryValues raw format output by query name, with absent optional queries omitted.
     * @param headers encoded request headers.
     * @param body optional media type and encoded body bytes, sent with that media type as `Content-Type`.
     * @return the received status, headers, and body bytes, for every HTTP status.
     * @throws java.io.IOException when the exchange fails.
     * @throws InterruptedException when the calling thread is interrupted while waiting for the response.
     * @throws NoSuchElementException when a path value is missing.
     */
    fun exchange(
        method: Method,
        uri: Uri<*, *>,
        pathValues: Map<String, String> = emptyMap(),
        queryValues: Map<String, List<String>> = emptyMap(),
        headers: Map<String, List<String>> = emptyMap(),
        body: Pair<MediaType, ByteArray>? = null
    ): JavaHttpClientResponse {
        val request = HttpRequest.newBuilder(javaHttpClientUri(baseUri, uri, pathValues, queryValues))
        val publisher =
            if (body == null) {
                HttpRequest.BodyPublishers.noBody()
            } else {
                HttpRequest.BodyPublishers.ofByteArray(body.second)
            }
        request.method(method.name, publisher)
        headers.forEach { (name, values) -> values.forEach { value -> request.header(name, value) } }
        body?.let { (mediaType, _) -> request.setHeader("Content-Type", mediaType.value) }
        customizeRequest(request)
        val response = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray())
        return JavaHttpClientResponse(
            status = Status(response.statusCode()),
            headers = response.headers().map(),
            body = response.body()
        )
    }
}
