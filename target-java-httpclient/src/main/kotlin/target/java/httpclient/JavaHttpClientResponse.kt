package dev.akif.tapik.target.java.httpclient

import dev.akif.tapik.Status
import java.util.Collections

/**
 * A complete response received by a generated Java HttpClient client.
 *
 * @property status received HTTP status.
 * @param headers received header values, copied into immutable map and list snapshots.
 * @param body complete response bytes, copied when this value is created.
 */
class JavaHttpClientResponse(
    /** Received HTTP status. */
    val status: Status,
    headers: Map<String, List<String>>,
    body: ByteArray
) {
    /** Received header values, copied into an immutable map with immutable value lists. */
    val headers: Map<String, List<String>> =
        headers.entries
            .associateTo(LinkedHashMap()) { (name, values) -> name to Collections.unmodifiableList(values.toList()) }
            .let(Collections::unmodifiableMap)

    private val bodySnapshot: ByteArray = body.copyOf()

    /** Complete response bytes, returned as a fresh copy on each access. */
    val body: ByteArray
        get() = bodySnapshot.copyOf()

    /** First received `Content-Type` value, if any. */
    val contentType: String?
        get() = headerValues("Content-Type").firstOrNull()

    /**
     * Returns every value received for the header [name], compared case-insensitively.
     *
     * @param name header name.
     * @return received values in order, empty when the header is absent.
     */
    fun headerValues(name: String): List<String> =
        headers.entries
            .filter { (headerName, _) -> headerName.equals(name, ignoreCase = true) }
            .flatMap { (_, values) -> values }

    internal fun hasEmptyBody(): Boolean = bodySnapshot.isEmpty()

    /** Compares this value with [other], including body content. */
    override fun equals(other: Any?): Boolean =
        this === other ||
            other is JavaHttpClientResponse &&
            status == other.status &&
            headers == other.headers &&
            bodySnapshot.contentEquals(other.bodySnapshot)

    /** Returns a hash code consistent with [equals]. */
    override fun hashCode(): Int {
        var result = status.hashCode()
        result = 31 * result + headers.hashCode()
        result = 31 * result + bodySnapshot.contentHashCode()
        return result
    }

    /** Returns a string representation of this value. */
    override fun toString(): String =
        "JavaHttpClientResponse(status=$status, headers=$headers, body=${bodySnapshot.contentToString()})"
}

/**
 * Thrown by a generated Java HttpClient client when a response is not one the endpoint declares.
 *
 * Declared error statuses become ordinary response variants; this exception means the status matched no output, or the
 * headers or body did not conform to the matched output.
 *
 * @property endpointId ID of the called endpoint.
 * @property response complete received response.
 * @param message description of the mismatch.
 */
class UnexpectedResponseException(
    /** ID of the called endpoint. */
    val endpointId: String,
    /** Complete received response. */
    val response: JavaHttpClientResponse,
    message: String
) : RuntimeException(message)
