package dev.akif.tapik

import dev.akif.tapik.outcome.Outcome
import dev.akif.tapik.outcome.OutcomeError

/**
 * Default formats whose serialized representation is [String].
 *
 * Strings pass through unchanged. Booleans accept only `true` and `false`. Other formats use their standard parsers
 * and encoders; parse failures return [Outcome.Failure].
 */
object StringFormats : PlatformStringFormats {
    override val boolean: StringFormat<Boolean> =
        parsingFormat("Boolean", ScalarSchema(SchemaType.BOOLEAN), String::toBooleanStrict, Boolean::toString)

    override val byte: StringFormat<Byte> =
        parsingFormat("Byte", ScalarSchema(SchemaType.INTEGER, "int8"), String::toByte, Byte::toString)

    override val short: StringFormat<Short> =
        parsingFormat("Short", ScalarSchema(SchemaType.INTEGER, "int16"), String::toShort, Short::toString)

    override val int: StringFormat<Int> =
        parsingFormat("Int", ScalarSchema(SchemaType.INTEGER, "int32"), String::toInt, Int::toString)

    override val long: StringFormat<Long> =
        parsingFormat("Long", ScalarSchema(SchemaType.INTEGER, "int64"), String::toLong, Long::toString)

    override val float: StringFormat<Float> =
        parsingFormat("Float", ScalarSchema(SchemaType.NUMBER, "float"), String::toFloat, Float::toString)

    override val double: StringFormat<Double> =
        parsingFormat("Double", ScalarSchema(SchemaType.NUMBER, "double"), String::toDouble, Double::toString)

    override val string: StringFormat<String> =
        Format(
            codec = Codec(decoder = Decoder { Outcome.Success(it) }, encoder = Encoder { it }),
            schema = ScalarSchema(SchemaType.STRING)
        )
}

internal fun <Value : Any> parsingFormat(
    typeName: String,
    schema: ScalarSchema,
    decode: (String) -> Value,
    encode: (Value) -> String
): StringFormat<Value> =
    Format(
        codec =
            Codec(
                decoder =
                    Decoder { representation ->
                        try {
                            Outcome.Success(decode(representation))
                        } catch (cause: Exception) {
                            Outcome.Failure(
                                OutcomeError(
                                    message = "Cannot decode '$representation' as $typeName",
                                    cause = cause
                                )
                            )
                        }
                    },
                encoder = Encoder(encode)
            ),
        schema = schema
    )
