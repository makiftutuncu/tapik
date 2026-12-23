package dev.akif.tapik

/**
 * Builds named path variables, query parameters, and headers using tapik's default scalar formats.
 *
 * Each factory retains the concrete type of the value it creates.
 */
interface NamedDefaults<
    out BooleanDefault,
    out ByteDefault,
    out ShortDefault,
    out IntDefault,
    out LongDefault,
    out FloatDefault,
    out DoubleDefault,
    out BigIntegerDefault,
    out BigDecimalDefault,
    out StringDefault,
    out UuidDefault,
    out LocalDateDefault,
    out LocalTimeDefault,
    out LocalDateTimeDefault,
    out OffsetTimeDefault,
    out OffsetDateTimeDefault,
    out InstantDefault,
    out DurationDefault,
    out PeriodDefault
> : NamedScalarDefaults<
    BooleanDefault,
    ByteDefault,
    ShortDefault,
    IntDefault,
    LongDefault,
    FloatDefault,
    DoubleDefault,
    StringDefault
> {
    /** Builds the named [BooleanDefault]. */
    override fun boolean(name: String): BooleanDefault

    /** Builds the named [ByteDefault]. */
    override fun byte(name: String): ByteDefault

    /** Builds the named [ShortDefault]. */
    override fun short(name: String): ShortDefault

    /** Builds the named [IntDefault]. */
    override fun int(name: String): IntDefault

    /** Builds the named [LongDefault]. */
    override fun long(name: String): LongDefault

    /** Builds the named [FloatDefault]. */
    override fun float(name: String): FloatDefault

    /** Builds the named [DoubleDefault]. */
    override fun double(name: String): DoubleDefault

    /** Builds the named [BigIntegerDefault]. */
    fun bigInteger(name: String): BigIntegerDefault

    /** Builds the named [BigDecimalDefault]. */
    fun bigDecimal(name: String): BigDecimalDefault

    /** Builds the named [StringDefault]. */
    override fun string(name: String): StringDefault

    /** Builds the named [UuidDefault]. */
    fun uuid(name: String): UuidDefault

    /** Builds the named [LocalDateDefault]. */
    fun localDate(name: String): LocalDateDefault

    /** Builds the named [LocalTimeDefault]. */
    fun localTime(name: String): LocalTimeDefault

    /** Builds the named [LocalDateTimeDefault]. */
    fun localDateTime(name: String): LocalDateTimeDefault

    /** Builds the named [OffsetTimeDefault]. */
    fun offsetTime(name: String): OffsetTimeDefault

    /** Builds the named [OffsetDateTimeDefault]. */
    fun offsetDateTime(name: String): OffsetDateTimeDefault

    /** Builds the named [InstantDefault]. */
    fun instant(name: String): InstantDefault

    /** Builds the named [DurationDefault]. */
    fun duration(name: String): DurationDefault

    /** Builds the named [PeriodDefault]. */
    fun period(name: String): PeriodDefault
}
