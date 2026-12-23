package dev.akif.tapik

/**
 * Builds named path variables, query parameters, and headers using tapik's default scalar formats.
 *
 * Each factory retains the concrete type of the value it creates.
 */
interface NamedScalarDefaults<
    out BooleanDefault,
    out ByteDefault,
    out ShortDefault,
    out IntDefault,
    out LongDefault,
    out FloatDefault,
    out DoubleDefault,
    out StringDefault
> {
    /** Builds the named [BooleanDefault]. */
    fun boolean(name: String): BooleanDefault

    /** Builds the named [ByteDefault]. */
    fun byte(name: String): ByteDefault

    /** Builds the named [ShortDefault]. */
    fun short(name: String): ShortDefault

    /** Builds the named [IntDefault]. */
    fun int(name: String): IntDefault

    /** Builds the named [LongDefault]. */
    fun long(name: String): LongDefault

    /** Builds the named [FloatDefault]. */
    fun float(name: String): FloatDefault

    /** Builds the named [DoubleDefault]. */
    fun double(name: String): DoubleDefault

    /** Builds the named [StringDefault]. */
    fun string(name: String): StringDefault
}
