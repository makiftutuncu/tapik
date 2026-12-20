package dev.akif.tapik.format.gson

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.TypeAdapterFactory
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import dev.akif.tapik.common.format.ValueType
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.KProperty1
import kotlin.reflect.full.declaredMemberProperties
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.jvm.isAccessible
import kotlin.reflect.jvm.javaType

/**
 * Encodes and decodes boxed Kotlin value classes as their underlying value.
 *
 * The JVM inlines a value class into fields of its type but boxes it in collections, nullable positions of primitive
 * types, and as a root value. Plain Gson then writes the boxed form as an object holding the underlying value. With
 * this factory registered every position uses the underlying value, so a value class has one wire shape. Boxed values
 * are created through the value class's constructor; inlined fields are written directly by Gson. Refined value types
 * are left to [ValueTypeAdapterFactory].
 */
object KotlinValueClassTypeAdapterFactory : TypeAdapterFactory {
    override fun <T : Any?> create(
        gson: Gson,
        type: TypeToken<T>
    ): TypeAdapter<T>? {
        val raw = type.rawType
        if (!raw.isAnnotationPresent(JvmInline::class.java)) return null
        val kotlinClass = raw.kotlin
        if (!kotlinClass.isValue || ValueType::class.java.isAssignableFrom(raw)) return null
        @Suppress("UNCHECKED_CAST")
        return KotlinValueClassTypeAdapter(gson, kotlinClass) as TypeAdapter<T>
    }
}

/**
 * Registers [KotlinValueClassTypeAdapterFactory] and [ValueTypeAdapterFactory], which tapik's derived Gson formats
 * require for value classes and refined value types.
 *
 * @return this builder.
 */
fun GsonBuilder.withTapikTypes(): GsonBuilder =
    registerTypeAdapterFactory(KotlinValueClassTypeAdapterFactory).registerTypeAdapterFactory(ValueTypeAdapterFactory)

internal class KotlinValueClassTypeAdapter(
    gson: Gson,
    valueClass: KClass<*>
) : TypeAdapter<Any?>() {
    private val constructor: KFunction<Any> =
        requireNotNull(valueClass.primaryConstructor) { "Value class '${valueClass.qualifiedName}' has no constructor" }
            .apply { isAccessible = true }

    private val property: KProperty1<Any, *> =
        valueClass.declaredMemberProperties
            .single { property -> property.name == constructor.parameters.single().name }
            .let {
                @Suppress("UNCHECKED_CAST")
                it as KProperty1<Any, *>
            }.apply { isAccessible = true }

    @Suppress("UNCHECKED_CAST")
    private val underlying: TypeAdapter<Any?> =
        gson.getAdapter(
            TypeToken.get(
                constructor.parameters
                    .single()
                    .type.javaType
            )
        ) as TypeAdapter<Any?>

    override fun write(
        out: JsonWriter,
        value: Any?
    ) {
        if (value == null) out.nullValue() else underlying.write(out, property.get(value))
    }

    override fun read(reader: JsonReader): Any? {
        if (reader.peek() == JsonToken.NULL) {
            reader.nextNull()
            return null
        }
        return constructor.call(underlying.read(reader))
    }
}
