package dev.akif.tapik.common.server

import java.nio.charset.Charset
import java.nio.charset.IllegalCharsetNameException

/**
 * One parsed `Content-Type` value or `Accept` element.
 *
 * Type and subtype are lowercase. Parameter names are lowercase keys in declaration order, and values keep their wire
 * spelling, including quotes, until [parameterValue] decodes them.
 */
internal class MediaRange private constructor(
    val type: String,
    val subtype: String,
    private val parameters: Map<String, String>,
    val quality: Double
) {
    val isWildcardType: Boolean get() = type == WILDCARD

    val isWildcardSubtype: Boolean get() = subtype == WILDCARD || subtype.startsWith("*+")

    /** Non-quality parameter names, lowercase, in declaration order. */
    val representationParameterNames: List<String> = parameters.keys.filter { it != QUALITY_PARAMETER }

    private val subtypeSuffix: String?
        get() = subtype.lastIndexOf('+').takeIf { it != -1 }?.let { subtype.substring(it + 1) }

    fun parameterValue(name: String): String? = parameters[name.lowercase()]?.decodedParameterValue()

    fun isCompatibleWith(other: MediaRange): Boolean {
        if (isWildcardType || other.isWildcardType) return true
        if (type != other.type) return false
        if (subtype == other.subtype) return true
        if (!isWildcardSubtype && !other.isWildcardSubtype) return false
        if (subtype == WILDCARD || other.subtype == WILDCARD) return true
        val suffix = subtypeSuffix
        val otherSuffix = other.subtypeSuffix
        return when {
            isWildcardSubtype && suffix != null -> suffix == other.subtype || suffix == otherSuffix
            other.isWildcardSubtype && otherSuffix != null -> subtype == otherSuffix || otherSuffix == suffix
            else -> false
        }
    }

    companion object {
        /** Parses one media range, returning `null` when [value] is not a valid range. */
        fun parse(value: String): MediaRange? = MediaRangeParser(value).parse()

        /**
         * Splits an `Accept` [value] into ranges, returning `null` when any non-empty element is invalid.
         */
        fun parseAll(value: String): List<MediaRange>? = splitAccept(value).map { parse(it) ?: return null }
    }

    private class MediaRangeParser(
        private val input: String
    ) {
        private var index = 0

        fun parse(): MediaRange? {
            skipWhitespace()
            val type = token() ?: return null
            val subtype: String
            if (peek() == '/') {
                index++
                subtype = token() ?: return null
            } else if (type == WILDCARD) {
                subtype = WILDCARD
            } else {
                return null
            }
            if (type == WILDCARD && subtype != WILDCARD) return null

            val parameters = linkedMapOf<String, String>()
            while (true) {
                skipWhitespace()
                if (index == input.length) break
                if (peek() != ';') return null
                index++
                skipWhitespace()
                if (index == input.length || peek() == ';') continue
                val name = token()?.lowercase() ?: return null
                skipWhitespace()
                if (peek() != '=') return null
                index++
                skipWhitespace()
                val parameterValue = (if (peek() == '"') quotedString() else token()) ?: return null
                if (parameters.put(name, parameterValue) != null) return null
            }

            val quality =
                parameters[QUALITY_PARAMETER]?.let { raw ->
                    raw
                        .decodedParameterValue()
                        .toJvmDoubleOrNull()
                        ?.takeIf { it >= 0.0 && it <= 1.0 } ?: return null
                } ?: 1.0
            parameters[CHARSET_PARAMETER]?.let { raw ->
                if (!raw.decodedParameterValue().isSupportedCharset()) return null
            }
            return MediaRange(type.lowercase(), subtype.lowercase(), parameters, quality)
        }

        private fun peek(): Char? = input.getOrNull(index)

        private fun skipWhitespace() {
            while (peek() == ' ' || peek() == '\t') index++
        }

        private fun token(): String? {
            val start = index
            while (peek()?.isToken() == true) index++
            return input.substring(start, index).ifEmpty { null }
        }

        private fun quotedString(): String? {
            val start = index
            index++
            while (index < input.length) {
                when (input[index]) {
                    '\\' -> index += 2
                    '"' -> return input.substring(start, ++index)
                    else -> index++
                }
            }
            return null
        }
    }
}

/**
 * Splits on commas outside double-quoted strings, trimming elements and ignoring empty ones. A backslash inside a
 * quoted string escapes the next character.
 */
private fun splitAccept(value: String): List<String> {
    val elements = mutableListOf<String>()
    var inQuotes = false
    var start = 0
    var index = 0
    while (index < value.length) {
        when (value[index]) {
            '"' -> inQuotes = !inQuotes
            '\\' -> if (inQuotes) index++
            ',' ->
                if (!inQuotes) {
                    elements += value.substring(start, index)
                    start = index + 1
                }
        }
        index++
    }
    elements += value.substring(start)
    return elements.map { element -> element.trim { it <= ' ' } }.filter(String::isNotEmpty)
}

/** Decodes a double-quoted value and its quoted-pair escapes; returns any other value unchanged. */
private fun String.decodedParameterValue(): String {
    if (length < 2 || first() != '"' || last() != '"') return this
    return buildString {
        var index = 1
        while (index < this@decodedParameterValue.lastIndex) {
            if (this@decodedParameterValue[index] == '\\' && index + 1 < this@decodedParameterValue.lastIndex) {
                index++
            }
            append(this@decodedParameterValue[index++])
        }
    }
}

private fun String.toJvmDoubleOrNull(): Double? =
    try {
        java.lang.Double.parseDouble(this)
    } catch (_: NumberFormatException) {
        null
    }

private fun String.isSupportedCharset(): Boolean =
    try {
        Charset.isSupported(this)
    } catch (_: IllegalCharsetNameException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

private fun Char.isToken(): Boolean = this in TOKEN_CHARACTERS

private val TOKEN_CHARACTERS: Set<Char> =
    buildSet {
        addAll('a'..'z')
        addAll('A'..'Z')
        addAll('0'..'9')
        addAll("!#$%&'*+-.^_`|~".toList())
    }

private const val WILDCARD: String = "*"
internal const val QUALITY_PARAMETER: String = "q"
internal const val CHARSET_PARAMETER: String = "charset"
