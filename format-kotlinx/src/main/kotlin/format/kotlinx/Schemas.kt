package dev.akif.tapik.format.kotlinx

import dev.akif.tapik.*
import dev.akif.tapik.common.format.SchemaDerivationException
import dev.akif.tapik.common.format.builtInSchema
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.ClassDiscriminatorMode
import kotlinx.serialization.json.Json

/**
 * Derives a tapik schema from [serializer] and [registry] using [Json.Default].
 *
 * @param serializer serializer whose descriptor describes the value.
 * @param registry custom schemas for types encountered during derivation.
 * @return the schema for the serialized value.
 * @throws SchemaDerivationException when the descriptor cannot be represented by tapik's schema types.
 */
fun deriveSchema(
    serializer: KSerializer<*>,
    registry: KotlinxSchemaRegistry = KotlinxSchemaRegistry.Default
): Schema = deriveSchema(Json.Default, serializer, registry)

/**
 * Derives a tapik schema from [descriptor] and [registry] using [Json.Default].
 *
 * @param descriptor descriptor that describes the value.
 * @param registry custom schemas for types encountered during derivation.
 * @return the schema for the described value.
 * @throws SchemaDerivationException when the descriptor cannot be represented by tapik's schema types.
 */
fun deriveSchema(
    descriptor: SerialDescriptor,
    registry: KotlinxSchemaRegistry = KotlinxSchemaRegistry.Default
): Schema = deriveSchema(Json.Default, descriptor, registry)

/**
 * Derives a tapik schema from [serializer], the selected JSON [format], and [registry].
 *
 * @param format JSON settings that affect the serialized shape.
 * @param serializer serializer whose descriptor describes the value.
 * @param registry custom schemas for types encountered during derivation.
 * @return the schema for the serialized value.
 * @throws SchemaDerivationException when the descriptor cannot be represented by tapik's schema types.
 */
fun deriveSchema(
    format: Json,
    serializer: KSerializer<*>,
    registry: KotlinxSchemaRegistry = KotlinxSchemaRegistry.Default
): Schema = deriveSchema(format, serializer.descriptor, registry)

/**
 * Derives a tapik schema from [descriptor], the selected JSON [format], and [registry].
 *
 * @param format JSON settings that affect the serialized shape.
 * @param descriptor descriptor that describes the value.
 * @param registry custom schemas for types encountered during derivation.
 * @return the schema for the described value.
 * @throws SchemaDerivationException when the descriptor cannot be represented by tapik's schema types.
 */
fun deriveSchema(
    format: Json,
    descriptor: SerialDescriptor,
    registry: KotlinxSchemaRegistry = KotlinxSchemaRegistry.Default
): Schema = KotlinxSchemaDeriver(format, registry).derive(descriptor)

internal class KotlinxSchemaDeriver(
    val format: Json,
    private val registry: KotlinxSchemaRegistry
) {
    fun derive(
        descriptor: SerialDescriptor,
        activeSchemas: Set<String> = emptySet(),
        includeNullability: Boolean = true
    ): Schema = deriveDescriptor(descriptor, activeSchemas, includeNullability)

    @OptIn(ExperimentalSerializationApi::class)
    private fun deriveDescriptor(
        descriptor: SerialDescriptor,
        activeSchemas: Set<String>,
        includeNullability: Boolean
    ): Schema {
        if (includeNullability && descriptor.isNullable) {
            return NullableSchema(derive(descriptor, activeSchemas, includeNullability = false))
        }

        registry.schema(descriptor)?.let { return it }
        // A refined value type is transparent: derive its raw descriptor's schema, without its name.
        ValueTypeDescriptors.rawOf(descriptor)?.let { raw -> return derive(raw, activeSchemas) }
        builtInSchema(descriptor.schemaKey)?.let { return it }

        if (descriptor.isInline) {
            require(descriptor.elementsCount == 1) {
                "Inline descriptor '${descriptor.serialName}' must contain exactly one element"
            }
            return derive(descriptor.getElementDescriptor(0), activeSchemas)
                .named(descriptor.serialName)
        }

        val schemaName = schemaName(descriptor)
        val isReferenceable =
            descriptor.kind == StructureKind.CLASS ||
                descriptor.kind == StructureKind.OBJECT ||
                descriptor.kind is PolymorphicKind
        if (isReferenceable && schemaName in activeSchemas) {
            return ReferenceSchema(schemaName)
        }

        return when (descriptor.kind) {
            PrimitiveKind.BOOLEAN -> ScalarSchema(SchemaType.BOOLEAN)
            PrimitiveKind.BYTE,
            PrimitiveKind.SHORT,
            PrimitiveKind.INT -> ScalarSchema(SchemaType.INTEGER, format = "int32")
            PrimitiveKind.LONG -> ScalarSchema(SchemaType.INTEGER, format = "int64")
            PrimitiveKind.FLOAT -> ScalarSchema(SchemaType.NUMBER, format = "float")
            PrimitiveKind.DOUBLE -> ScalarSchema(SchemaType.NUMBER, format = "double")
            PrimitiveKind.CHAR,
            PrimitiveKind.STRING -> ScalarSchema(SchemaType.STRING)
            StructureKind.LIST ->
                ArraySchema(items = derive(descriptor.getElementDescriptor(0), activeSchemas))
            StructureKind.MAP ->
                MapSchema(
                    keys = derive(descriptor.getElementDescriptor(0), activeSchemas),
                    values = derive(descriptor.getElementDescriptor(1), activeSchemas)
                )
            StructureKind.CLASS,
            StructureKind.OBJECT -> deriveObjectSchema(descriptor, activeSchemas)
            SerialKind.ENUM ->
                EnumSchema(
                    values = List(descriptor.elementsCount, descriptor::getElementName),
                    name = descriptor.serialName
                )
            PolymorphicKind.OPEN,
            PolymorphicKind.SEALED -> derivePolymorphicSchema(descriptor, activeSchemas)
            SerialKind.CONTEXTUAL ->
                throw SchemaDerivationException(
                    "Unsupported Kotlin serialization descriptor kind '${descriptor.kind}' for '${descriptor.serialName}'"
                )
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun deriveObjectSchema(
        descriptor: SerialDescriptor,
        activeSchemas: Set<String>
    ): ObjectSchema {
        if (format.configuration.classDiscriminatorMode == ClassDiscriminatorMode.ALL_JSON_OBJECTS) {
            throw SchemaDerivationException(
                "Kotlin serialization ClassDiscriminatorMode.ALL_JSON_OBJECTS is unsupported for '${descriptor.serialName}'"
            )
        }

        val properties = linkedMapOf<String, SchemaProperty>()
        val nestedActiveSchemas = activeSchemas + descriptor.serialName

        repeat(descriptor.elementsCount) { index ->
            properties[descriptor.getElementName(index)] =
                SchemaProperty(
                    schema = derive(descriptor.getElementDescriptor(index), nestedActiveSchemas),
                    required = !descriptor.isElementOptional(index),
                    deprecated = false
                )
        }

        return ObjectSchema(properties = properties, name = descriptor.serialName)
    }
}
