package dev.akif.tapik

import dev.akif.tapik.valuetypes.DecodeResult

/** Decodes a serialized [Representation] into a [Value]. */
fun interface Decoder<in Representation : Any, out Value : Any> {
    /**
     * Decodes [representation]. Return [DecodeResult.Failure] for invalid input; exceptions thrown by this decoder
     * propagate to the caller.
     */
    fun decode(representation: Representation): DecodeResult<Value>
}

/** Encodes a [Value] into its serialized [Representation]. */
fun interface Encoder<in Value : Any, out Representation : Any> {
    /** Encodes [value]. Exceptions thrown by this encoder propagate to the caller. */
    fun encode(value: Value): Representation
}

/**
 * Bidirectional conversion between a Kotlin [Value] and serialized [Representation].
 *
 * @param Value Kotlin value type.
 * @param Representation serialized representation type.
 * @property decoder serialized-to-Kotlin conversion.
 * @property encoder Kotlin-to-serialized conversion.
 */
data class Codec<Value : Any, Representation : Any>(
    /** Serialized-to-Kotlin conversion. */
    val decoder: Decoder<Representation, Value>,
    /** Kotlin-to-serialized conversion. */
    val encoder: Encoder<Value, Representation>
) {
    /** Decodes [representation]; exceptions thrown by [decoder] propagate to the caller. */
    fun decode(representation: Representation): DecodeResult<Value> = decoder.decode(representation)

    /** Encodes [value]; exceptions thrown by [encoder] propagate to the caller. */
    fun encode(value: Value): Representation = encoder.encode(value)
}
