package dev.akif.tapik.format.gson

import com.google.gson.reflect.TypeToken
import dev.akif.tapik.Schema
import dev.akif.tapik.common.format.SchemaProvider
import dev.akif.tapik.common.format.SchemaRegistry
import kotlin.reflect.KClass

/** Produces a schema for a resolved Gson type. */
typealias GsonSchemaProvider = SchemaProvider<TypeToken<*>>

/**
 * Immutable custom-schema registrations used during recursive Gson schema derivation.
 *
 * Registrations match the resolved raw Java class. Adding another registration for the same class replaces the
 * earlier registration in the returned registry.
 */
class GsonSchemaRegistry private constructor(
    private val registry: SchemaRegistry<Class<*>, TypeToken<*>>
) {
    /** Creates an empty schema registry. */
    constructor() : this(SchemaRegistry())

    /**
     * Returns a registry that uses [schema] whenever [type] is encountered.
     *
     * @param type class whose resolved Gson types use this schema.
     * @param schema caller-supplied schema.
     * @return a new registry with this registration.
     */
    fun <Value : Any> withSchema(
        type: Class<Value>,
        schema: Schema
    ): GsonSchemaRegistry = withSchemaProvider(type) { schema }

    /**
     * Returns a registry that uses [schema] whenever [type] is encountered.
     *
     * @param type Kotlin class whose resolved Gson types use this schema.
     * @param schema caller-supplied schema.
     * @return a new registry with this registration.
     */
    fun <Value : Any> withSchema(
        type: KClass<Value>,
        schema: Schema
    ): GsonSchemaRegistry = withSchema(type.java, schema)

    /**
     * Returns a registry that invokes [provider] whenever [type] is encountered.
     *
     * @param type class whose resolved Gson types use this provider.
     * @param provider derives a schema from the resolved Gson type.
     * @return a new registry with this registration.
     */
    fun <Value : Any> withSchemaProvider(
        type: Class<Value>,
        provider: GsonSchemaProvider
    ): GsonSchemaRegistry = GsonSchemaRegistry(registry.withProvider(type, provider))

    /**
     * Returns a registry that invokes [provider] whenever [type] is encountered.
     *
     * @param type Kotlin class whose resolved Gson types use this provider.
     * @param provider derives a schema from the resolved Gson type.
     * @return a new registry with this registration.
     */
    fun <Value : Any> withSchemaProvider(
        type: KClass<Value>,
        provider: GsonSchemaProvider
    ): GsonSchemaRegistry = withSchemaProvider(type.java, provider)

    /**
     * Returns a registry that uses [schema] whenever [Value] is encountered.
     *
     * @param Value Kotlin type whose resolved Gson types use this schema.
     * @param schema caller-supplied schema.
     * @return a new registry with this registration.
     */
    inline fun <reified Value : Any> withSchema(schema: Schema): GsonSchemaRegistry = withSchema(Value::class, schema)

    /**
     * Returns a registry that invokes [provider] whenever [Value] is encountered.
     *
     * @param Value Kotlin type whose resolved Gson types use this provider.
     * @param provider derives a schema from the resolved Gson type.
     * @return a new registry with this registration.
     */
    inline fun <reified Value : Any> withSchemaProvider(provider: GsonSchemaProvider): GsonSchemaRegistry =
        withSchemaProvider(Value::class, provider)

    internal fun schema(
        type: Class<*>,
        resolvedType: TypeToken<*>
    ): Schema? = registry.schema(type, resolvedType)

    /** Default Gson schema registry. */
    companion object {
        /** Empty registry used by Gson format builders unless another registry is supplied. */
        @JvmField
        val Default: GsonSchemaRegistry = GsonSchemaRegistry()
    }
}
