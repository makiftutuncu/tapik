package dev.akif.tapik

/**
 * Scalar formats sharing a serialized [Representation].
 *
 * @param Representation serialized representation type.
 */
actual interface FormatDefaults<Representation : Any> {
    /** The standard [Boolean] format. */
    actual val boolean: Format<Boolean, Representation>

    /** The standard [Byte] format. */
    actual val byte: Format<Byte, Representation>

    /** The standard [Short] format. */
    actual val short: Format<Short, Representation>

    /** The standard [Int] format. */
    actual val int: Format<Int, Representation>

    /** The standard [Long] format. */
    actual val long: Format<Long, Representation>

    /** The standard [Float] format. */
    actual val float: Format<Float, Representation>

    /** The standard [Double] format. */
    actual val double: Format<Double, Representation>

    /** The identity [String] format. */
    actual val string: Format<String, Representation>
}

/** Supplies the shared string formats. */
actual interface PlatformStringFormats : FormatDefaults<String>

/** Platform scalar defaults for [PathVariable]. */
actual interface PathVariableDefaults :
    NamedScalarDefaults<
        PathVariable<Boolean>,
        PathVariable<Byte>,
        PathVariable<Short>,
        PathVariable<Int>,
        PathVariable<Long>,
        PathVariable<Float>,
        PathVariable<Double>,
        PathVariable<String>
    >

/** Platform scalar defaults for [QueryParameter]. */
actual interface QueryParameterDefaults :
    NamedScalarDefaults<
        QueryParameter<Boolean, Required>,
        QueryParameter<Byte, Required>,
        QueryParameter<Short, Required>,
        QueryParameter<Int, Required>,
        QueryParameter<Long, Required>,
        QueryParameter<Float, Required>,
        QueryParameter<Double, Required>,
        QueryParameter<String, Required>
    >

/** Platform scalar defaults for [Header]. */
actual interface HeaderDefaults :
    NamedScalarDefaults<
        Header<Boolean, Required>,
        Header<Byte, Required>,
        Header<Short, Required>,
        Header<Int, Required>,
        Header<Long, Required>,
        Header<Float, Required>,
        Header<Double, Required>,
        Header<String, Required>
    >
