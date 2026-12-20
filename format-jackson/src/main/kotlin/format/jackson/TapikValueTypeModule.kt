package dev.akif.tapik.format.jackson

import dev.akif.tapik.common.format.RefinedValueType
import dev.akif.tapik.common.format.RefinementException
import dev.akif.tapik.common.format.ValueType
import dev.akif.tapik.common.format.refinedValueTypeOf
import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.core.Version
import tools.jackson.databind.BeanDescription
import tools.jackson.databind.DeserializationConfig
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.JacksonModule
import tools.jackson.databind.JavaType
import tools.jackson.databind.SerializationConfig
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.ValueSerializer
import tools.jackson.databind.deser.Deserializers
import tools.jackson.databind.ser.Serializers
import kotlin.reflect.jvm.javaType
import com.fasterxml.jackson.annotation.JsonFormat as JsonFormatAnnotation

/**
 * Jackson module that serializes every refined [ValueType] exactly as its raw value and deserializes it through its
 * smart constructor.
 *
 * tapik's default `ObjectMapper` registers it. A supplied mapper must register it after the Jackson Kotlin module, so
 * its serializers take precedence over the Kotlin module's value-class handling:
 *
 * ```kotlin
 * val mapper = jsonMapper { addModules(kotlinModule(), TapikValueTypeModule) }
 * ```
 */
object TapikValueTypeModule : JacksonModule() {
    override fun getModuleName(): String = "tapik-value-types"

    override fun version(): Version = Version.unknownVersion()

    override fun setupModule(context: SetupContext) {
        context.addSerializers(ValueTypeSerializers)
        context.addDeserializers(ValueTypeDeserializers)
    }
}

private object ValueTypeSerializers : Serializers {
    override fun findSerializer(
        config: SerializationConfig,
        type: JavaType,
        beanDescRef: BeanDescription.Supplier?,
        formatOverrides: JsonFormatAnnotation.Value?
    ): ValueSerializer<*>? = refinedValueTypeOf(type.rawClass.kotlin)?.let(::TapikValueTypeSerializer)
}

private object ValueTypeDeserializers : Deserializers.Base() {
    override fun findBeanDeserializer(
        type: JavaType,
        config: DeserializationConfig,
        beanDescRef: BeanDescription.Supplier?
    ): ValueDeserializer<*>? = refinedValueTypeOf(type.rawClass.kotlin)?.let(::TapikValueTypeDeserializer)

    override fun hasDeserializerFor(
        config: DeserializationConfig,
        valueType: Class<*>
    ): Boolean = ValueType::class.java.isAssignableFrom(valueType)
}

/** Writes a refined value as its raw value. */
internal class TapikValueTypeSerializer(
    private val refined: RefinedValueType
) : ValueSerializer<Any>() {
    override fun handledType(): Class<*> = refined.type.java

    override fun serialize(
        value: Any,
        generator: JsonGenerator,
        context: SerializationContext
    ) {
        val rawType = context.constructType(refined.rawType.javaType)
        context.findValueSerializer(rawType).serialize(refined.encode(value), generator, context)
    }
}

/** Reads a raw value and refines it through the smart constructor, throwing [RefinementException] on failure. */
internal class TapikValueTypeDeserializer(
    private val refined: RefinedValueType
) : ValueDeserializer<Any>() {
    override fun handledType(): Class<*> = refined.type.java

    override fun deserialize(
        parser: JsonParser,
        context: DeserializationContext
    ): Any {
        val raw: Any = context.readValue(parser, context.constructType(refined.rawType.javaType))
        return refined.decodeOrThrow(raw)
    }
}
