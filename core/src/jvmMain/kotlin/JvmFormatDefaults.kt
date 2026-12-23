package dev.akif.tapik

import java.math.BigDecimal
import java.math.BigInteger
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.OffsetTime
import java.time.Period
import java.util.UUID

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

    /** The standard [BigInteger] format. */
    val bigInteger: Format<BigInteger, Representation>

    /** The standard [BigDecimal] format. */
    val bigDecimal: Format<BigDecimal, Representation>

    /** The identity [String] format. */
    actual val string: Format<String, Representation>

    /** The standard [UUID] format. */
    val uuid: Format<UUID, Representation>

    /** The standard [LocalDate] format. */
    val localDate: Format<LocalDate, Representation>

    /** The standard [LocalTime] format. */
    val localTime: Format<LocalTime, Representation>

    /** The standard [LocalDateTime] format. */
    val localDateTime: Format<LocalDateTime, Representation>

    /** The standard [OffsetTime] format. */
    val offsetTime: Format<OffsetTime, Representation>

    /** The standard [OffsetDateTime] format. */
    val offsetDateTime: Format<OffsetDateTime, Representation>

    /** The standard [Instant] format. */
    val instant: Format<Instant, Representation>

    /** The standard [Duration] format. */
    val duration: Format<Duration, Representation>

    /** The standard [Period] format. */
    val period: Format<Period, Representation>
}

/** Adds the standard Java number, UUID, and time formats to [StringFormats]. */
actual interface PlatformStringFormats : FormatDefaults<String> {
    override val bigInteger: StringFormat<BigInteger>
        get() = JvmStringFormats.bigInteger

    override val bigDecimal: StringFormat<BigDecimal>
        get() = JvmStringFormats.bigDecimal

    override val uuid: StringFormat<UUID>
        get() = JvmStringFormats.uuid

    override val localDate: StringFormat<LocalDate>
        get() = JvmStringFormats.localDate

    override val localTime: StringFormat<LocalTime>
        get() = JvmStringFormats.localTime

    override val localDateTime: StringFormat<LocalDateTime>
        get() = JvmStringFormats.localDateTime

    override val offsetTime: StringFormat<OffsetTime>
        get() = JvmStringFormats.offsetTime

    override val offsetDateTime: StringFormat<OffsetDateTime>
        get() = JvmStringFormats.offsetDateTime

    override val instant: StringFormat<Instant>
        get() = JvmStringFormats.instant

    override val duration: StringFormat<Duration>
        get() = JvmStringFormats.duration

    override val period: StringFormat<Period>
        get() = JvmStringFormats.period
}
