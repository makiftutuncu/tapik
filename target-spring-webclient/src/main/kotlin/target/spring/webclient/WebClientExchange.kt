package dev.akif.tapik.target.spring.webclient

import dev.akif.tapik.MediaType
import dev.akif.tapik.Status
import java.util.Collections

/**
 * An encoded WebClient request body.
 *
 * @property mediaType content type of [bytes].
 * @param bytes encoded body bytes, copied when this value is created.
 */
class WebClientRequestBody(
    /** Content type of [bytes]. */
    val mediaType: MediaType,
    bytes: ByteArray
) {
    private val byteSnapshot: ByteArray = bytes.copyOf()

    /** Encoded request bytes, returned as a fresh copy on each access. */
    val bytes: ByteArray
        get() = byteSnapshot.copyOf()

    /** Returns [mediaType] for destructuring. */
    operator fun component1(): MediaType = mediaType

    /** Returns the encoded [bytes] for destructuring. */
    operator fun component2(): ByteArray = bytes

    /** Returns a copy, snapshotting [bytes]. */
    fun copy(
        mediaType: MediaType = this.mediaType,
        bytes: ByteArray = this.bytes
    ): WebClientRequestBody = WebClientRequestBody(mediaType, bytes)

    /** Compares this value with [other]. */
    override fun equals(other: Any?): Boolean =
        this === other ||
            other is WebClientRequestBody &&
            mediaType == other.mediaType &&
            byteSnapshot.contentEquals(other.byteSnapshot)

    /** Returns a hash code consistent with [equals]. */
    override fun hashCode(): Int = 31 * mediaType.hashCode() + byteSnapshot.contentHashCode()

    /** Returns a string representation of this value. */
    override fun toString(): String =
        "WebClientRequestBody(mediaType=$mediaType, bytes=${byteSnapshot.contentToString()})"
}

/**
 * A raw response received by [WebClientTransport].
 *
 * @property status received HTTP status.
 * @property mediaType received content type, when present.
 * @param headers received header values, copied into immutable map and list snapshots.
 * @param body complete response bytes, copied when this value is created.
 */
class WebClientResponse(
    /** Received HTTP status. */
    val status: Status,
    headers: Map<String, List<String>>,
    /** Received content type, when present. */
    val mediaType: MediaType?,
    body: ByteArray
) {
    /** Received header values, copied into an immutable map with immutable value lists. */
    val headers: Map<String, List<String>> = headers.snapshotHeaders()

    private val bodySnapshot: ByteArray = body.copyOf()

    /** Complete response bytes, returned as a fresh copy on each access. */
    val body: ByteArray
        get() = bodySnapshot.copyOf()

    internal fun hasEmptyBody(): Boolean = bodySnapshot.isEmpty()

    /** Returns [status] for destructuring. */
    operator fun component1(): Status = status

    /** Returns [headers] for destructuring. */
    operator fun component2(): Map<String, List<String>> = headers

    /** Returns [mediaType] for destructuring. */
    operator fun component3(): MediaType? = mediaType

    /** Returns a copy of [body] for destructuring. */
    operator fun component4(): ByteArray = body

    /** Returns a copy, snapshotting [headers] and [body]. */
    fun copy(
        status: Status = this.status,
        headers: Map<String, List<String>> = this.headers,
        mediaType: MediaType? = this.mediaType,
        body: ByteArray = this.body
    ): WebClientResponse = WebClientResponse(status, headers, mediaType, body)

    /** Compares this value with [other]. */
    override fun equals(other: Any?): Boolean =
        this === other ||
            other is WebClientResponse &&
            status == other.status &&
            headers == other.headers &&
            mediaType == other.mediaType &&
            bodySnapshot.contentEquals(other.bodySnapshot)

    /** Returns a hash code consistent with [equals]. */
    override fun hashCode(): Int {
        var result = status.hashCode()
        result = 31 * result + headers.hashCode()
        result = 31 * result + mediaType.hashCode()
        result = 31 * result + bodySnapshot.contentHashCode()
        return result
    }

    /** Returns a string representation of this value. */
    override fun toString(): String =
        "WebClientResponse(status=$status, headers=$headers, mediaType=$mediaType, body=${bodySnapshot.contentToString()})"
}

private fun Map<String, List<String>>.snapshotHeaders(): Map<String, List<String>> =
    entries
        .associateTo(LinkedHashMap()) { (name, values) ->
            name to Collections.unmodifiableList(values.toList())
        }.let(Collections::unmodifiableMap)
