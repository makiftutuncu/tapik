package dev.akif.tapik.target.spring.webclient

import dev.akif.tapik.Method
import dev.akif.tapik.common.spring.toHttpMethod
import dev.akif.tapik.common.spring.toMediaType
import dev.akif.tapik.common.spring.toSpringMediaType
import dev.akif.tapik.common.spring.toStatus
import dev.akif.tapik.common.spring.toTapikHeaders
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.util.UriBuilder
import reactor.core.publisher.Mono
import java.net.URI

/**
 * Executes encoded tapik requests with Spring's non-blocking [WebClient].
 *
 * @property client underlying Spring client, whose base URL, filters, codecs, and connector are used.
 */
class WebClientTransport(
    /** Underlying Spring client, whose base URL, filters, codecs, and connector are used. */
    val client: WebClient
) {
    /**
     * Exchanges one encoded request without interpreting endpoint outputs.
     *
     * Nothing is sent until the returned [Mono] is subscribed, and every subscription sends the request again.
     *
     * @param method HTTP method to send.
     * @param uri resolves the request URI using the client's configured URI builder.
     * @param headers encoded request headers.
     * @param body optional encoded request body.
     * @return a [Mono] emitting exactly one raw response, with empty bytes for an empty body, for every HTTP status.
     * Transport failures are emitted as error signals unchanged.
     */
    fun exchange(
        method: Method,
        uri: (UriBuilder) -> URI,
        headers: Map<String, List<String>> = emptyMap(),
        body: WebClientRequestBody? = null
    ): Mono<WebClientResponse> {
        val request =
            client
                .method(method.toHttpMethod())
                .uri(uri)
                .headers { springHeaders ->
                    headers.forEach { (name, values) -> springHeaders.addAll(name, values) }
                }
        val withBody =
            if (body == null) {
                request
            } else {
                request
                    .contentType(body.mediaType.toSpringMediaType())
                    .bodyValue(body.bytes)
            }
        return withBody.exchangeToMono { response ->
            response
                .bodyToMono(ByteArray::class.java)
                .defaultIfEmpty(EMPTY_BODY)
                .map { bytes ->
                    WebClientResponse(
                        status = response.statusCode().toStatus(),
                        headers = response.headers().asHttpHeaders().toTapikHeaders(),
                        mediaType =
                            response
                                .headers()
                                .contentType()
                                .orElse(null)
                                ?.toMediaType(),
                        body = bytes
                    )
                }
        }
    }
}

private val EMPTY_BODY: ByteArray = ByteArray(0)
