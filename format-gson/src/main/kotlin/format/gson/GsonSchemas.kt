package dev.akif.tapik.format.gson

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonPrimitive
import com.google.gson.TypeAdapter
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import dev.akif.tapik.*
import dev.akif.tapik.common.format.RefinedValueType
import dev.akif.tapik.common.format.SchemaDerivationException
import dev.akif.tapik.common.format.builtInSchema
import dev.akif.tapik.common.format.refinedValueTypeOf
import kotlin.reflect.KClass
import kotlin.reflect.KType
import kotlin.reflect.full.createType
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.isSubclassOf
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.full.withNullability
import kotlin.reflect.jvm.javaType
import kotlin.reflect.jvm.kotlinProperty

/**
 * Derives a tapik schema from Gson [format], Kotlin [type], and custom [registry].
 *
 * @param format Gson instance whose adapters, field naming, and exclusions determine the wire shape.
 * @param type Kotlin type to describe.
 * @param registry custom schemas for types encountered during derivation.
 * @return the schema for [type].
 * @throws SchemaDerivationException when the type or its Gson wire shape is unsupported.
 */
fun deriveSchema(
    format: Gson,
    type: KType,
    registry: GsonSchemaRegistry = GsonSchemaRegistry.Default
): Schema = GsonDerivation(format, registry).derive(type).schema

/** A derived schema and the matching structure that decoding validates JSON trees against. */
internal class GsonDerived(
    val schema: Schema,
    val validation: GsonValidation
)

internal class GsonDerivation(
    private val gson: Gson,
    private val registry: GsonSchemaRegistry
) {
    private val objects: MutableMap<String, GsonShape.Object> = linkedMapOf()

    fun derive(type: KType): GsonDerived {
        val (schema, shape) = derive(type, activeObjects = emptySet(), includeNullability = true)
        return GsonDerived(schema, GsonValidation(shape, objects))
    }

    private fun derive(
        type: KType,
        activeObjects: Set<String>,
        includeNullability: Boolean
    ): Pair<Schema, GsonShape> {
        if (includeNullability && type.isMarkedNullable) {
            val (schema, shape) = derive(type.withNullability(false), activeObjects, includeNullability = false)
            return NullableSchema(schema) to GsonShape.Nullable(shape)
        }
        val classifier =
            type.classifier as? KClass<*>
                ?: throw SchemaDerivationException("Unsupported Gson Kotlin type '$type'")
        val name = classifier.qualifiedName ?: classifier.java.name
        val token = TypeToken.get(type.javaType)
        registry.schema(classifier.java, token)?.let { schema -> return schema to GsonShape.Any }
        refinedValueTypeOf(classifier)?.let { refined -> return deriveRefined(refined, name, activeObjects) }
        if (classifier.java.isAnnotationPresent(JsonAdapter::class.java)) unsupported(name, "@JsonAdapter")
        if (classifier.java.name.startsWith("java.time.")) {
            unsupported(name, "type ${classifier.java.name} without a built-in Gson adapter")
        }
        builtInSchema(classifier.java)?.let { schema ->
            requireStandardAdapter(token, name)
            return schema to GsonShape.Scalar(schema.type)
        }
        return when {
            classifier.isValue -> deriveValueClass(classifier, name, activeObjects)
            classifier.java.isEnum -> deriveEnum(classifier, token, name)
            classifier.isSubclassOf(Map::class) -> deriveMap(type, token, name, activeObjects)
            classifier.isSubclassOf(Collection::class) || classifier.java.isArray ->
                deriveArray(type, classifier, token, name, activeObjects)
            classifier.isSealed -> unsupported(name, "sealed type")
            classifier.java.isInterface -> unsupported(name, "interface type")
            classifier.isAbstract -> unsupported(name, "abstract type")
            name in activeObjects -> ReferenceSchema(name) to GsonShape.Reference(name)
            else -> deriveObject(classifier, token, name, activeObjects)
        }
    }

    private fun deriveRefined(
        refined: RefinedValueType,
        name: String,
        activeObjects: Set<String>
    ): Pair<Schema, GsonShape> {
        // A value-class KType resolves to its inlined JVM type, so look up the refined class itself.
        val adapter =
            adapter(TypeToken.get(refined.type.java), name) as? ValueTypeAdapter
                ?: unsupported(name, "refined value type without withTapikTypes() registered")
        val (schema, shape) = derive(refined.rawType, activeObjects, includeNullability = true)
        return schema to GsonShape.Refined(shape, adapter)
    }

    private fun deriveValueClass(
        classifier: KClass<*>,
        name: String,
        activeObjects: Set<String>
    ): Pair<Schema, GsonShape> {
        // A value-class KType resolves to its inlined JVM type, so look up the boxed class itself.
        if (adapter(TypeToken.get(classifier.java), name) !is KotlinValueClassTypeAdapter) {
            unsupported(name, "value class without KotlinValueClassTypeAdapterFactory registered")
        }
        val parameter =
            classifier.primaryConstructor?.parameters?.singleOrNull()
                ?: throw SchemaDerivationException("Value class '$name' must have exactly one constructor parameter")
        val (schema, shape) = derive(parameter.type, activeObjects, includeNullability = true)
        return schema.named(name) to shape
    }

    private fun deriveEnum(
        classifier: KClass<*>,
        token: TypeToken<*>,
        name: String
    ): Pair<Schema, GsonShape> {
        requireStandardAdapter(token, name)
        val values =
            classifier.java.enumConstants.map { constant ->
                val encoded = gson.toJsonTree(constant)
                if (encoded !is JsonPrimitive || !encoded.isString) {
                    unsupported(name, "enum constant $constant that does not encode as a string")
                }
                encoded.asString
            }
        if (values.distinct().size != values.size) unsupported(name, "enum constants with duplicate encoded values")
        return EnumSchema(values, name) to GsonShape.Enum(values)
    }

    private fun deriveMap(
        type: KType,
        token: TypeToken<*>,
        name: String,
        activeObjects: Set<String>
    ): Pair<Schema, GsonShape> {
        requireStandardAdapter(token, name)
        val keyType = typeArgument(type, 0, name)
        val keyClass = keyType.classifier as? KClass<*>
        val stringKey =
            keyClass != null &&
                !keyType.isMarkedNullable &&
                (
                    keyClass.java.isEnum ||
                        builtInSchema(keyClass.java) != null &&
                        !keyClass.java.name.startsWith("java.time.")
                )
        if (!stringKey) {
            unsupported(name, "map keys of type '$keyType'; map keys must encode as JSON strings")
        }
        val (keys, _) = derive(keyType, activeObjects, includeNullability = true)
        val (values, valueShape) = derive(typeArgument(type, 1, name), activeObjects, includeNullability = true)
        return MapSchema(keys, values) to GsonShape.Map(valueShape)
    }

    private fun deriveArray(
        type: KType,
        classifier: KClass<*>,
        token: TypeToken<*>,
        name: String,
        activeObjects: Set<String>
    ): Pair<Schema, GsonShape> {
        requireStandardAdapter(token, name)
        val itemType =
            type.arguments.firstOrNull()?.type
                ?: classifier.java.componentType
                    ?.takeIf(Class<*>::isPrimitive)
                    ?.kotlin
                    ?.createType()
                ?: throw SchemaDerivationException("Gson type '$type' requires an element type")
        val (items, itemShape) = derive(itemType, activeObjects, includeNullability = true)
        return ArraySchema(items) to GsonShape.Array(itemShape)
    }

    private fun deriveObject(
        classifier: KClass<*>,
        token: TypeToken<*>,
        name: String,
        activeObjects: Set<String>
    ): Pair<Schema, GsonShape> {
        requireStandardAdapter(token, name)
        if (!adapter(token, name).javaClass.name.contains("ReflectiveTypeAdapterFactory")) {
            unsupported(name, "type adapter ${adapter(token, name).javaClass.name}")
        }
        val shape = objects.getOrPut(name) { GsonShape.Object(name) }
        val properties = linkedMapOf<String, SchemaProperty>()
        val shapes = mutableListOf<GsonShape.Property>()
        val nestedActiveObjects = activeObjects + name
        generateSequence(classifier.java) { type -> type.superclass }
            .takeWhile { type -> type != Any::class.java }
            .flatMap { type -> type.declaredFields.asSequence() }
            .filterNot { field ->
                val serializationExcluded = gson.excluder().excludeField(field, true)
                val deserializationExcluded = gson.excluder().excludeField(field, false)
                if (serializationExcluded != deserializationExcluded) {
                    unsupported("$name.${field.name}", "asymmetric field exclusion")
                }
                serializationExcluded && deserializationExcluded
            }.forEach { field ->
                val location = "$name.${field.name}"
                if (field.isAnnotationPresent(JsonAdapter::class.java)) unsupported(location, "@JsonAdapter")
                val property = field.kotlinProperty ?: unsupported(location, "field without a Kotlin property")
                val jsonName =
                    field.getAnnotation(SerializedName::class.java)?.let { annotation ->
                        if (annotation.alternate.isNotEmpty()) {
                            unsupported(location, "@SerializedName alternate names")
                        }
                        annotation.value
                    } ?: gson.fieldNamingStrategy().translateName(field)
                val required = !property.returnType.isMarkedNullable
                val (schema, propertyShape) =
                    derive(property.returnType, nestedActiveObjects, includeNullability = true)
                val previous =
                    properties.put(
                        jsonName,
                        SchemaProperty(
                            schema = schema,
                            required = required,
                            deprecated = property.findAnnotation<Deprecated>() != null
                        )
                    )
                if (previous != null) {
                    throw SchemaDerivationException("Duplicate Gson property '$jsonName' for '$name'")
                }
                shapes += GsonShape.Property(jsonName, required, propertyShape)
            }
        shape.properties = shapes
        return ObjectSchema(properties, name) to GsonShape.Reference(name)
    }

    private fun typeArgument(
        type: KType,
        index: Int,
        name: String
    ): KType =
        type.arguments.getOrNull(index)?.type
            ?: throw SchemaDerivationException("Gson type '$name' requires type argument ${index + 1}")

    private fun adapter(
        token: TypeToken<*>,
        location: String
    ): TypeAdapter<*> =
        try {
            gson.getAdapter(token)
        } catch (failure: RuntimeException) {
            unsupported(location, failure.message ?: "type adapter resolution failure")
        }

    private fun requireStandardAdapter(
        token: TypeToken<*>,
        location: String
    ) {
        val actual = adapter(token, location).javaClass
        val standard =
            STANDARD_GSON.mapNotNull { standardGson ->
                runCatching { standardGson.getAdapter(token).javaClass }.getOrNull()
            }
        if (actual !in standard) unsupported(location, "custom type adapter or serialization policy '${actual.name}'")
    }
}

/** The JSON structure a derived Gson format accepts, checked before Gson binds a decoded tree. */
internal sealed interface GsonShape {
    /** Any JSON value; used where a registered schema applies. */
    data object Any : GsonShape

    data class Nullable(
        val shape: GsonShape
    ) : GsonShape

    data class Scalar(
        val type: SchemaType
    ) : GsonShape

    data class Enum(
        val values: List<String>
    ) : GsonShape

    data class Array(
        val items: GsonShape
    ) : GsonShape

    data class Map(
        val values: GsonShape
    ) : GsonShape

    class Object(
        val name: String
    ) : GsonShape {
        var properties: List<Property> = emptyList()
    }

    data class Reference(
        val name: String
    ) : GsonShape

    /** A refined value type's raw [shape], refined by [adapter] after the raw shape is valid. */
    class Refined(
        val shape: GsonShape,
        val adapter: ValueTypeAdapter
    ) : GsonShape

    data class Property(
        val name: String,
        val required: Boolean,
        val shape: GsonShape
    )
}

private fun unsupported(
    location: String,
    behavior: String
): Nothing =
    throw SchemaDerivationException(
        "Unsupported Gson $behavior at '$location'; provide an explicit schema for the root value or register " +
            "the type in GsonSchemaRegistry"
    )

private val STANDARD_GSON: List<Gson> =
    listOf(
        GsonBuilder().withTapikTypes().create(),
        GsonBuilder().withTapikTypes().serializeSpecialFloatingPointValues().create()
    )
