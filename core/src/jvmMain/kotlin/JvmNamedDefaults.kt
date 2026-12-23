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

/** Platform scalar defaults for [PathVariable]. */
actual interface PathVariableDefaults :
    NamedDefaults<
        PathVariable<Boolean>,
        PathVariable<Byte>,
        PathVariable<Short>,
        PathVariable<Int>,
        PathVariable<Long>,
        PathVariable<Float>,
        PathVariable<Double>,
        PathVariable<BigInteger>,
        PathVariable<BigDecimal>,
        PathVariable<String>,
        PathVariable<UUID>,
        PathVariable<LocalDate>,
        PathVariable<LocalTime>,
        PathVariable<LocalDateTime>,
        PathVariable<OffsetTime>,
        PathVariable<OffsetDateTime>,
        PathVariable<Instant>,
        PathVariable<Duration>,
        PathVariable<Period>
    > {
    override fun bigInteger(name: String): PathVariable<BigInteger> = PathVariable(name, format.bigInteger)

    override fun bigDecimal(name: String): PathVariable<BigDecimal> = PathVariable(name, format.bigDecimal)

    override fun uuid(name: String): PathVariable<UUID> = PathVariable(name, format.uuid)

    override fun localDate(name: String): PathVariable<LocalDate> = PathVariable(name, format.localDate)

    override fun localTime(name: String): PathVariable<LocalTime> = PathVariable(name, format.localTime)

    override fun localDateTime(name: String): PathVariable<LocalDateTime> = PathVariable(name, format.localDateTime)

    override fun offsetTime(name: String): PathVariable<OffsetTime> = PathVariable(name, format.offsetTime)

    override fun offsetDateTime(name: String): PathVariable<OffsetDateTime> = PathVariable(name, format.offsetDateTime)

    override fun instant(name: String): PathVariable<Instant> = PathVariable(name, format.instant)

    override fun duration(name: String): PathVariable<Duration> = PathVariable(name, format.duration)

    override fun period(name: String): PathVariable<Period> = PathVariable(name, format.period)
}

/** Platform scalar defaults for [QueryParameter]. */
actual interface QueryParameterDefaults :
    NamedDefaults<
        QueryParameter<Boolean, Required>,
        QueryParameter<Byte, Required>,
        QueryParameter<Short, Required>,
        QueryParameter<Int, Required>,
        QueryParameter<Long, Required>,
        QueryParameter<Float, Required>,
        QueryParameter<Double, Required>,
        QueryParameter<BigInteger, Required>,
        QueryParameter<BigDecimal, Required>,
        QueryParameter<String, Required>,
        QueryParameter<UUID, Required>,
        QueryParameter<LocalDate, Required>,
        QueryParameter<LocalTime, Required>,
        QueryParameter<LocalDateTime, Required>,
        QueryParameter<OffsetTime, Required>,
        QueryParameter<OffsetDateTime, Required>,
        QueryParameter<Instant, Required>,
        QueryParameter<Duration, Required>,
        QueryParameter<Period, Required>
    > {
    override fun bigInteger(name: String): QueryParameter<BigInteger, Required> =
        QueryParameter(name, format.bigInteger, Required)

    override fun bigDecimal(name: String): QueryParameter<BigDecimal, Required> =
        QueryParameter(name, format.bigDecimal, Required)

    override fun uuid(name: String): QueryParameter<UUID, Required> = QueryParameter(name, format.uuid, Required)

    override fun localDate(name: String): QueryParameter<LocalDate, Required> =
        QueryParameter(name, format.localDate, Required)

    override fun localTime(name: String): QueryParameter<LocalTime, Required> =
        QueryParameter(name, format.localTime, Required)

    override fun localDateTime(name: String): QueryParameter<LocalDateTime, Required> =
        QueryParameter(name, format.localDateTime, Required)

    override fun offsetTime(name: String): QueryParameter<OffsetTime, Required> =
        QueryParameter(name, format.offsetTime, Required)

    override fun offsetDateTime(name: String): QueryParameter<OffsetDateTime, Required> =
        QueryParameter(name, format.offsetDateTime, Required)

    override fun instant(name: String): QueryParameter<Instant, Required> =
        QueryParameter(name, format.instant, Required)

    override fun duration(name: String): QueryParameter<Duration, Required> =
        QueryParameter(name, format.duration, Required)

    override fun period(name: String): QueryParameter<Period, Required> = QueryParameter(name, format.period, Required)
}

/** Platform scalar defaults for [Header]. */
actual interface HeaderDefaults :
    NamedDefaults<
        Header<Boolean, Required>,
        Header<Byte, Required>,
        Header<Short, Required>,
        Header<Int, Required>,
        Header<Long, Required>,
        Header<Float, Required>,
        Header<Double, Required>,
        Header<BigInteger, Required>,
        Header<BigDecimal, Required>,
        Header<String, Required>,
        Header<UUID, Required>,
        Header<LocalDate, Required>,
        Header<LocalTime, Required>,
        Header<LocalDateTime, Required>,
        Header<OffsetTime, Required>,
        Header<OffsetDateTime, Required>,
        Header<Instant, Required>,
        Header<Duration, Required>,
        Header<Period, Required>
    > {
    override fun bigInteger(name: String): Header<BigInteger, Required> = Header(name, format.bigInteger, Required)

    override fun bigDecimal(name: String): Header<BigDecimal, Required> = Header(name, format.bigDecimal, Required)

    override fun uuid(name: String): Header<UUID, Required> = Header(name, format.uuid, Required)

    override fun localDate(name: String): Header<LocalDate, Required> = Header(name, format.localDate, Required)

    override fun localTime(name: String): Header<LocalTime, Required> = Header(name, format.localTime, Required)

    override fun localDateTime(name: String): Header<LocalDateTime, Required> =
        Header(name, format.localDateTime, Required)

    override fun offsetTime(name: String): Header<OffsetTime, Required> = Header(name, format.offsetTime, Required)

    override fun offsetDateTime(name: String): Header<OffsetDateTime, Required> =
        Header(name, format.offsetDateTime, Required)

    override fun instant(name: String): Header<Instant, Required> = Header(name, format.instant, Required)

    override fun duration(name: String): Header<Duration, Required> = Header(name, format.duration, Required)

    override fun period(name: String): Header<Period, Required> = Header(name, format.period, Required)
}
