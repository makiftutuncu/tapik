package dev.akif.tapik.format.jackson

import dev.akif.tapik.*
import dev.akif.tapik.common.format.SchemaDerivationException
import dev.akif.tapik.common.format.builtInSchema
import dev.akif.tapik.common.format.refinedValueTypeOf
import tools.jackson.databind.JavaType
import tools.jackson.databind.ObjectMapper
import kotlin.reflect.KClass
import kotlin.reflect.KParameter
import kotlin.reflect.KProperty1
import kotlin.reflect.KType
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.isSubclassOf
import kotlin.reflect.full.memberProperties
import kotlin.reflect.full.primaryConstructor
import kotlin.reflect.full.withNullability
import kotlin.reflect.jvm.javaType

/**
 * Derives a tapik schema from Jackson [format], Kotlin [type], and custom [registry].
 *
 * @param format mapper whose serialization settings determine the wire shape.
 * @param type Kotlin type to describe.
 * @param registry custom schemas for types encountered during derivation.
 * @return the schema for [type].
 * @throws SchemaDerivationException when the type or its Jackson wire shape is unsupported.
 */
fun deriveSchema(
    format: ObjectMapper,
    type: KType,
    registry: JacksonSchemaRegistry = JacksonSchemaRegistry.Default
): Schema = deriveSchema(format, type, registry, activeObjects = emptySet(), includeNullability = true)

private fun deriveSchema(
    format: ObjectMapper,
    type: KType,
    registry: JacksonSchemaRegistry,
    activeObjects: Set<String>,
    includeNullability: Boolean
): Schema {
    if (includeNullability && type.isMarkedNullable) {
        return NullableSchema(
            deriveSchema(format, type.withNullability(false), registry, activeObjects, includeNullability = false)
        )
    }

    val classifier =
        type.classifier as? KClass<*>
            ?: throw SchemaDerivationException("Unsupported Jackson Kotlin type '$type'")
    val name = classifier.qualifiedName ?: classifier.java.name
    val jacksonType = format.typeFactory.constructType(type.javaType)
    registry.schema(classifier.java, jacksonType)?.let { return it }
    refinedValueTypeOf(classifier)?.let { refined ->
        // A value-class KType resolves to its inlined JVM type, so check the refined class itself.
        requireTapikValueTypeSerialization(format, format.typeFactory.constructType(classifier.java), name)
        return deriveSchema(format, refined.rawType, registry, activeObjects, includeNullability = true)
    }
    requireSupportedJacksonSerialization(format, jacksonType, registry)
    builtInSchema(classifier.java)?.let { return it }

    if (classifier.isValue) {
        val parameter =
            classifier.primaryConstructor?.parameters?.singleOrNull()
                ?: throw SchemaDerivationException("Value class '$name' must have exactly one constructor parameter")
        return deriveSchema(format, parameter.type, registry, activeObjects, includeNullability = true).named(name)
    }
    if (classifier.isSealed) {
        throw SchemaDerivationException("Unsupported sealed Jackson type '$name'")
    }
    if (name in activeObjects) {
        return ReferenceSchema(name)
    }

    return deriveStructuredSchema(format, type, classifier, name, registry, activeObjects)
}

private fun deriveStructuredSchema(
    format: ObjectMapper,
    type: KType,
    classifier: KClass<*>,
    name: String,
    registry: JacksonSchemaRegistry,
    activeObjects: Set<String>
): Schema =
    when {
        classifier.java.isEnum ->
            EnumSchema(
                values = deriveEnumValues(format, classifier.java, name),
                name = name
            )
        classifier.isSubclassOf(Map::class) -> {
            val keyClass =
                type.arguments
                    .firstOrNull()
                    ?.type
                    ?.classifier as? KClass<*>
            if (keyClass != null && refinedValueTypeOf(keyClass) != null) {
                throw SchemaDerivationException(
                    "Unsupported Jackson map key type '${keyClass.qualifiedName}' on '$name'; refined value types " +
                        "cannot be map keys"
                )
            }
            MapSchema(
                keys = deriveTypeArgument(format, type, 0, registry, activeObjects),
                values = deriveTypeArgument(format, type, 1, registry, activeObjects)
            )
        }
        classifier.isSubclassOf(Collection::class) || classifier.java.isArray ->
            ArraySchema(items = deriveTypeArgument(format, type, 0, registry, activeObjects))
        else -> deriveObjectSchema(format, type, classifier, name, registry, activeObjects)
    }

private fun deriveTypeArgument(
    format: ObjectMapper,
    type: KType,
    index: Int,
    registry: JacksonSchemaRegistry,
    activeObjects: Set<String>
): Schema {
    val argument =
        type.arguments.getOrNull(index)?.type
            ?: throw SchemaDerivationException("Jackson type '$type' requires type argument ${index + 1}")
    return deriveSchema(format, argument, registry, activeObjects, includeNullability = true)
}

private fun deriveObjectSchema(
    format: ObjectMapper,
    type: KType,
    classifier: KClass<*>,
    name: String,
    registry: JacksonSchemaRegistry,
    activeObjects: Set<String>
): ObjectSchema {
    val jacksonType = format.typeFactory.constructType(type.javaType)
    val configuration = format.serializationConfig()
    val introspector = configuration.classIntrospectorInstance()
    val classDefinition = introspector.introspectClassAnnotations(jacksonType)
    val description = introspector.introspectForSerialization(jacksonType, classDefinition)
    val ignored = description.ignoredPropertyNames
    val definitions = description.findProperties()
    val properties = classifier.memberProperties.associateBy(KProperty1<*, *>::name)
    val parameters =
        classifier.primaryConstructor
            ?.parameters
            .orEmpty()
            .associateBy(KParameter::name)
    val schemaProperties = linkedMapOf<String, SchemaProperty>()
    val nestedActiveObjects = activeObjects + name

    definitions
        .asSequence()
        .filter { definition -> definition.couldSerialize() && definition.name !in ignored }
        .forEach { definition ->
            val internalName = definition.internalName
            val property = properties[internalName]
            val parameter = parameters[internalName]
            val propertySchema =
                property?.returnType?.let { propertyType ->
                    deriveSchema(format, propertyType, registry, nestedActiveObjects, includeNullability = true)
                } ?: deriveJavaSchema(format, definition.primaryType, registry, nestedActiveObjects)
            val previous =
                schemaProperties.put(
                    definition.name,
                    SchemaProperty(
                        schema = propertySchema,
                        required = parameter?.isOptional == false || parameter == null && definition.isRequired,
                        deprecated =
                            property?.findAnnotation<Deprecated>() != null ||
                                parameter?.findAnnotation<Deprecated>() != null
                    )
                )
            if (previous != null) {
                throw SchemaDerivationException("Duplicate Jackson property '${definition.name}' for '$name'")
            }
        }

    return ObjectSchema(properties = schemaProperties, name = name)
}

private fun deriveJavaSchema(
    format: ObjectMapper,
    type: JavaType,
    registry: JacksonSchemaRegistry,
    activeObjects: Set<String>
): Schema {
    val raw = type.rawClass.kotlin
    val name = raw.qualifiedName ?: type.rawClass.name
    registry.schema(type)?.let { return it }
    requireSupportedJacksonSerialization(format, type, registry)
    builtInSchema(type.rawClass)?.let { return it }
    if (name in activeObjects) {
        return ReferenceSchema(name)
    }
    return when {
        type.isEnumType ->
            EnumSchema(deriveEnumValues(format, type.rawClass, name), name)
        type.isMapLikeType ->
            MapSchema(
                keys = deriveJavaSchema(format, type.keyType, registry, activeObjects),
                values = deriveJavaSchema(format, type.contentType, registry, activeObjects)
            )
        type.isCollectionLikeType || type.isArrayType ->
            ArraySchema(deriveJavaSchema(format, type.contentType, registry, activeObjects))
        else ->
            throw SchemaDerivationException(
                "Jackson property type '$type' on '$name' has no corresponding Kotlin property"
            )
    }
}

private fun deriveEnumValues(
    format: ObjectMapper,
    enumType: Class<*>,
    name: String
): List<String> =
    enumType.enumConstants.map { constant ->
        val encoded = format.readTree(format.writeValueAsBytes(constant))
        if (!encoded.isString) {
            throw SchemaDerivationException("Jackson enum '$name' must serialize as strings")
        }
        encoded.stringValue()
    }
