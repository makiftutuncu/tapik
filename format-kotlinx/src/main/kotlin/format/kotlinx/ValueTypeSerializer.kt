package dev.akif.tapik.format.kotlinx

import dev.akif.tapik.valuetypes.DecodeResult
import dev.akif.tapik.valuetypes.RefinementException
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nonNullOriginal
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.Collections
import java.util.WeakHashMap

/**
 * Serializes the refined [ValueType] [Self] exactly as its [Raw] value and deserializes it through its smart
 * constructor.
 *
 * Extend it with an object and attach that object to the refined type, or to a property of it, with
 * `@Serializable(with = ...)`:
 *
 * ```kotlin
 * @Serializable(with = IsbnSerializer::class)
 * @JvmInline
 * value class Isbn private constructor(override val get: String) : ValueType<String, Isbn> {
 *     companion object : SmartConstructor<String, Isbn>(
 *         constructor = ::Isbn,
 *         validation = { raw -> if (raw.length == 13) null else DecodeError("ISBN must have 13 digits") }
 *     )
 * }
 *
 * object IsbnSerializer : ValueTypeSerializer<String, Isbn>(String.serializer(), Isbn)
 * ```
 *
 * The descriptor wraps [rawSerializer]'s descriptor under [serialName]. Schema derivation unwraps it, so a refined type
 * derives exactly its raw type's schema, while [KotlinxSchemaRegistry] registrations for [serialName] still apply.
 * A rejected raw value throws [RefinementException], whose errors the derived JSON format returns unchanged.
 *
 * @param serialName serial name of [Self], usually its qualified name. The secondary constructor derives it on the JVM.
 * @param rawSerializer serializer of the raw value.
 * @param constructor smart constructor of [Self].
 */
abstract class ValueTypeSerializer<Raw : Any, Self : ValueType<Raw, Self>>(
    serialName: String,
    private val rawSerializer: KSerializer<Raw>,
    private val constructor: SmartConstructor<Raw, Self>
) : KSerializer<Self> {
    /**
     * Creates a serializer whose serial name is the qualified name of the class owning [constructor] as its companion
     * object, or of [constructor]'s own class otherwise.
     *
     * The name is derived with JVM reflection; code that must stay platform independent passes the serial name
     * explicitly instead.
     *
     * @param rawSerializer serializer of the raw value.
     * @param constructor smart constructor of [Self].
     */
    constructor(
        rawSerializer: KSerializer<Raw>,
        constructor: SmartConstructor<Raw, Self>
    ) : this(jvmSerialName(constructor), rawSerializer, constructor)

    override val descriptor: SerialDescriptor = ValueTypeDescriptors.wrap(serialName, rawSerializer.descriptor)

    override fun serialize(
        encoder: Encoder,
        value: Self
    ) {
        encoder.encodeSerializableValue(rawSerializer, value.get)
    }

    override fun deserialize(decoder: Decoder): Self =
        when (val result = constructor.of(decoder.decodeSerializableValue(rawSerializer))) {
            is DecodeResult.Success -> result.value
            is DecodeResult.Failure -> throw RefinementException(result.errors)
        }
}

/**
 * Raw descriptors of refined types, keyed by the identity of their wrapping descriptors.
 *
 * Wrapping descriptors and their raw descriptors are only weakly retained through their serializers.
 */
internal object ValueTypeDescriptors {
    private val raws: MutableMap<SerialDescriptor, SerialDescriptor> = Collections.synchronizedMap(WeakHashMap())

    @OptIn(ExperimentalSerializationApi::class)
    fun wrap(
        serialName: String,
        raw: SerialDescriptor
    ): SerialDescriptor = SerialDescriptor(serialName, raw).also { wrapped -> raws[wrapped] = raw }

    /** Returns the raw descriptor of a refined type's possibly nullable [descriptor], or `null`. */
    @OptIn(ExperimentalSerializationApi::class)
    fun rawOf(descriptor: SerialDescriptor): SerialDescriptor? = raws[descriptor.nonNullOriginal]
}

private fun jvmSerialName(constructor: SmartConstructor<*, *>): String {
    val type = constructor::class
    val owner = if (type.isCompanion) type.java.enclosingClass.kotlin else type
    return owner.qualifiedName ?: owner.java.name
}
