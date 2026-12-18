package dev.akif.tapik.format.gson

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.reflect.TypeToken
import dev.akif.tapik.ByteArrayFormat
import dev.akif.tapik.Codec
import dev.akif.tapik.Decoder
import dev.akif.tapik.Encoder
import dev.akif.tapik.Format
import dev.akif.tapik.Schema
import dev.akif.tapik.common.format.FormatCacheKeyEquality
import dev.akif.tapik.common.format.SchemaDerivationException
import dev.akif.tapik.common.format.WeakScopedFormatCache
import dev.akif.tapik.common.format.decodeCatching
import kotlin.reflect.KType
import kotlin.reflect.jvm.javaType
import kotlin.reflect.typeOf

private object GsonFormatCache {
    val formats: WeakScopedFormatCache<GsonSchemaRegistry, Gson, KType, ByteArrayFormat<*>> =
        WeakScopedFormatCache(FormatCacheKeyEquality.STRUCTURAL)
}

@PublishedApi
internal val DefaultGson: Gson = GsonBuilder().withTapikValueClasses().create()

/**
 * Builds or reuses a JSON byte-array format for [type], [format], and [registry].
 *
 * A derived format decodes strict JSON only, and validates it against the derived schema before Gson binds it, so
 * Kotlin nullability and JSON value kinds hold even though Gson itself would bind missing, `null`, or coerced values.
 * An explicit [schema] bypasses derivation, validation, and caching; the caller owns its agreement with Gson's wire
 * shape.
 *
 * @param format Gson instance used to encode and decode values.
 * @param type Kotlin value type.
 * @param schema optional caller-supplied schema for the value.
 * @param registry custom schemas used during schema derivation.
 * @return a JSON format backed by Gson.
 * @throws SchemaDerivationException when the Kotlin type or Gson shape is unsupported.
 */
@Suppress("UNCHECKED_CAST")
fun <Value : Any> jsonFormat(
    format: Gson,
    type: KType,
    schema: Schema? = null,
    registry: GsonSchemaRegistry = GsonSchemaRegistry.Default
): ByteArrayFormat<Value> {
    if (schema != null) return createJsonFormat(format, type, schema, validation = null)
    return GsonFormatCache.formats.getOrPut(registry, format, type) {
        val derived = GsonDerivation(format, registry).derive(type)
        createJsonFormat<Value>(format, type, derived.schema, derived.validation)
    } as ByteArrayFormat<Value>
}

@Suppress("UNCHECKED_CAST")
private fun <Value : Any> createJsonFormat(
    format: Gson,
    type: KType,
    schema: Schema,
    validation: GsonValidation?
): ByteArrayFormat<Value> {
    val javaType = type.javaType
    val adapter = format.getAdapter(TypeToken.get(javaType)) as TypeAdapter<Any?>
    return Format(
        codec =
            Codec(
                decoder =
                    Decoder { bytes ->
                        decodeCatching("JSON decoding failed") {
                            val tree = parseStrictJson(bytes)
                            validation?.check(tree)
                            val value = adapter.fromJsonTree(tree)
                            requireNotNull(value) { "Gson decoded null for non-null type '$type'" }
                            value as Value
                        }
                    },
                encoder = Encoder { value -> format.toJson(value, javaType).encodeToByteArray() }
            ),
        schema = schema
    )
}

/**
 * Builds a JSON format for [Value]. Without a caller-supplied root [schema], its schema is derived with [registry].
 * Supplying a root schema bypasses derivation, decoding validation, and format caching.
 *
 * @param format Gson instance used to encode and decode values.
 * @param schema optional caller-supplied schema for the value.
 * @param registry custom schemas used during schema derivation.
 * @return a JSON format backed by Gson.
 * @throws SchemaDerivationException when schema derivation is required but the Kotlin type or Gson shape is
 * unsupported.
 */
inline fun <reified Value : Any> jsonFormat(
    format: Gson = DefaultGson,
    schema: Schema? = null,
    registry: GsonSchemaRegistry = GsonSchemaRegistry.Default
): ByteArrayFormat<Value> = jsonFormat(format, typeOf<Value>(), schema, registry)
