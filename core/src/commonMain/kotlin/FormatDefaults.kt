package dev.akif.tapik

/**
 * Scalar formats sharing a serialized [Representation].
 *
 * @param Representation serialized representation type.
 */
expect interface FormatDefaults<Representation : Any> {
    /** The standard [Boolean] format. */
    val boolean: Format<Boolean, Representation>

    /** The standard [Byte] format. */
    val byte: Format<Byte, Representation>

    /** The standard [Short] format. */
    val short: Format<Short, Representation>

    /** The standard [Int] format. */
    val int: Format<Int, Representation>

    /** The standard [Long] format. */
    val long: Format<Long, Representation>

    /** The standard [Float] format. */
    val float: Format<Float, Representation>

    /** The standard [Double] format. */
    val double: Format<Double, Representation>

    /** The identity [String] format. */
    val string: Format<String, Representation>
}

/** Supplies the platform's additional default string formats to [StringFormats]. */
expect interface PlatformStringFormats : FormatDefaults<String>

/**
 * Builds a format for enum [Value] using exact constant names as wire values.
 *
 * Decoding is case-sensitive. Unknown names become structured failures identifying every accepted constant. The
 * schema contains the same constants in declaration order.
 */
inline fun <reified Value : Enum<Value>> FormatDefaults<String>.enumValue(): StringFormat<Value> =
    enumFormat(string, enumValues<Value>())

@PublishedApi
internal fun <Value : Enum<Value>> enumFormat(
    strings: StringFormat<String>,
    values: Array<Value>
): StringFormat<Value> {
    val names = values.map(Enum<Value>::name)
    val valuesByName = values.associateBy(Enum<Value>::name)
    val transformed =
        strings.transform(
            decode = { name ->
                valuesByName[name]
                    ?: throw IllegalArgumentException(
                        "Unknown enum value '$name'; expected one of $names"
                    )
            },
            encode = Enum<Value>::name
        )
    return transformed.copy(schema = EnumSchema(names))
}
