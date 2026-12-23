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

internal object JvmStringFormats {
    val bigInteger: StringFormat<BigInteger> =
        parsingFormat("BigInteger", ScalarSchema(SchemaType.INTEGER), ::BigInteger, BigInteger::toString)

    val bigDecimal: StringFormat<BigDecimal> =
        parsingFormat("BigDecimal", ScalarSchema(SchemaType.NUMBER, "decimal"), ::BigDecimal, BigDecimal::toString)

    val uuid: StringFormat<UUID> =
        parsingFormat("UUID", ScalarSchema(SchemaType.STRING, "uuid"), UUID::fromString, UUID::toString)

    val localDate: StringFormat<LocalDate> =
        parsingFormat("LocalDate", ScalarSchema(SchemaType.STRING, "date"), LocalDate::parse, LocalDate::toString)

    val localTime: StringFormat<LocalTime> =
        parsingFormat("LocalTime", ScalarSchema(SchemaType.STRING, "time-local"), LocalTime::parse, LocalTime::toString)

    val localDateTime: StringFormat<LocalDateTime> =
        parsingFormat(
            "LocalDateTime",
            ScalarSchema(SchemaType.STRING, "date-time-local"),
            LocalDateTime::parse,
            LocalDateTime::toString
        )

    val offsetTime: StringFormat<OffsetTime> =
        parsingFormat("OffsetTime", ScalarSchema(SchemaType.STRING, "time"), OffsetTime::parse, OffsetTime::toString)

    val offsetDateTime: StringFormat<OffsetDateTime> =
        parsingFormat(
            "OffsetDateTime",
            ScalarSchema(SchemaType.STRING, "date-time"),
            OffsetDateTime::parse,
            OffsetDateTime::toString
        )

    val instant: StringFormat<Instant> =
        parsingFormat("Instant", ScalarSchema(SchemaType.STRING, "date-time"), Instant::parse, Instant::toString)

    val duration: StringFormat<Duration> =
        parsingFormat("Duration", ScalarSchema(SchemaType.STRING, "duration"), Duration::parse, Duration::toString)

    val period: StringFormat<Period> =
        parsingFormat("Period", ScalarSchema(SchemaType.STRING, "duration"), Period::parse, Period::toString)
}
