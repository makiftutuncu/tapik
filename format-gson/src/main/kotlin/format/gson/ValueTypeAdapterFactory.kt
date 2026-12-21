package dev.akif.tapik.format.gson

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.TypeAdapter
import com.google.gson.TypeAdapterFactory
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import dev.akif.tapik.common.format.RefinedValueType
import dev.akif.tapik.common.format.refinedValueTypeOf
import dev.akif.tapik.valuetypes.DecodeResult
import dev.akif.tapik.valuetypes.ValueType
import kotlin.reflect.jvm.javaType

/**
 * Encodes every refined [ValueType] exactly as its raw value and decodes it through its smart constructor.
 *
 * Gson writes and reads value-class fields that the JVM inlines directly, without consulting any adapter. tapik's
 * derived Gson formats therefore also run the smart constructor while validating decoded JSON, so inlined positions
 * are refined too. A rejected raw value throws [dev.akif.tapik.valuetypes.RefinementException]. [withTapikTypes]
 * registers this factory.
 */
object ValueTypeAdapterFactory : TypeAdapterFactory {
    override fun <T : Any?> create(
        gson: Gson,
        type: TypeToken<T>
    ): TypeAdapter<T>? {
        val refined = refinedValueTypeOf(type.rawType.kotlin) ?: return null
        @Suppress("UNCHECKED_CAST")
        return ValueTypeAdapter(gson, refined) as TypeAdapter<T>
    }
}

internal class ValueTypeAdapter(
    gson: Gson,
    private val refined: RefinedValueType
) : TypeAdapter<Any?>() {
    @Suppress("UNCHECKED_CAST")
    private val raw: TypeAdapter<Any?> =
        gson.getAdapter(TypeToken.get(refined.rawType.javaType)) as TypeAdapter<Any?>

    override fun write(
        out: JsonWriter,
        value: Any?
    ) {
        if (value == null) out.nullValue() else raw.write(out, refined.encode(value))
    }

    override fun read(reader: JsonReader): Any? {
        if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            return null
        }
        return refined.decodeOrThrow(requireNotNull(raw.read(reader)))
    }

    /**
     * Decodes [element] as the raw value and refines it.
     *
     * @return the smart constructor's result.
     */
    fun decode(element: JsonElement): DecodeResult<Any> = refined.decode(requireNotNull(raw.fromJsonTree(element)))
}
