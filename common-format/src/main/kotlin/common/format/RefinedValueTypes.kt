package dev.akif.tapik.common.format

import dev.akif.tapik.Codec
import dev.akif.tapik.Decoder
import dev.akif.tapik.Encoder
import dev.akif.tapik.Format
import dev.akif.tapik.valuetypes.DecodeResult
import dev.akif.tapik.valuetypes.RefinementException
import dev.akif.tapik.valuetypes.SmartConstructor
import dev.akif.tapik.valuetypes.ValueType
import kotlin.reflect.KClass
import kotlin.reflect.KType
import kotlin.reflect.KVisibility
import kotlin.reflect.full.allSupertypes
import kotlin.reflect.full.companionObjectInstance
import kotlin.reflect.full.isSubclassOf

/**
 * Runtime description of a refined [ValueType], resolved by [refinedValueTypeOf] for format integrations.
 *
 * @property type the refined type.
 * @property rawType the concrete raw type declared by [type]'s [ValueType] supertype.
 * @property constructor [type]'s smart constructor companion.
 */
class RefinedValueType internal constructor(
    val type: KClass<*>,
    val rawType: KType,
    val constructor: SmartConstructor<*, *>
) {
    /**
     * Refines a decoded [rawValue] through [constructor].
     *
     * @param rawValue a value of [rawType].
     * @return the refined value, or the smart constructor's failure.
     */
    @Suppress("UNCHECKED_CAST")
    fun decode(rawValue: Any): DecodeResult<Any> = (constructor as SmartConstructor<Any, *>).of(rawValue)

    /**
     * Returns the raw value of [value].
     *
     * @param value a value of [type].
     * @return its raw value, to be encoded as [rawType].
     */
    fun encode(value: Any): Any = (value as ValueType<*, *>).get

    /**
     * Refines a decoded [rawValue] through [constructor].
     *
     * @param rawValue a value of [rawType].
     * @return the refined value.
     * @throws RefinementException carrying the smart constructor's errors when [rawValue] is invalid.
     */
    fun decodeOrThrow(rawValue: Any): Any =
        when (val result = decode(rawValue)) {
            is DecodeResult.Success -> result.value
            is DecodeResult.Failure -> throw RefinementException(result.errors)
        }
}

/**
 * Resolves [type] as a refined value type.
 *
 * Only [type] and its supertypes and companion object are inspected; no other classes are discovered.
 *
 * @param type a type encountered by a format integration.
 * @return the refined value type, or `null` when [type] does not implement [ValueType].
 * @throws SchemaDerivationException when [type] has no [SmartConstructor] companion, a non-private constructor, or no
 * concrete raw type.
 */
fun refinedValueTypeOf(type: KClass<*>): RefinedValueType? {
    if (!type.isSubclassOf(ValueType::class) || type == ValueType::class) return null
    val name = type.qualifiedName ?: type.java.name
    val rawType =
        type.allSupertypes
            .first { supertype -> supertype.classifier == ValueType::class }
            .arguments
            .first()
            .type
            ?.takeIf { raw -> raw.classifier is KClass<*> && !raw.isMarkedNullable }
            ?: throw SchemaDerivationException("Refined value type '$name' must declare a concrete, non-null raw type")
    val constructor =
        type.companionObjectInstance as? SmartConstructor<*, *>
            ?: throw SchemaDerivationException(
                "Refined value type '$name' must have a SmartConstructor companion object"
            )
    if (type.constructors.any { candidate -> candidate.visibility != KVisibility.PRIVATE }) {
        throw SchemaDerivationException(
            "Refined value type '$name' must declare only private constructors, so its SmartConstructor is the only " +
                "way to create a value"
        )
    }
    return RefinedValueType(type, rawType, constructor)
}

/**
 * Returns a format for the refined type [Self] with this format's representation and schema.
 *
 * Encoding writes the raw value. Decoding decodes a [Raw] value and refines it through [constructor].
 *
 * @param constructor smart constructor of [Self].
 * @return a format for [Self].
 */
fun <Raw : Any, Self : ValueType<Raw, Self>, Representation : Any> Format<Raw, Representation>.refined(
    constructor: SmartConstructor<Raw, Self>
): Format<Self, Representation> =
    Format(
        codec =
            Codec(
                decoder =
                    Decoder { representation ->
                        when (val result = decode(representation)) {
                            is DecodeResult.Success -> constructor.of(result.value)
                            is DecodeResult.Failure -> result
                        }
                    },
                encoder = Encoder { value -> encode(value.get) }
            ),
        schema = schema
    )
