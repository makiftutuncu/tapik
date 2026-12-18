package dev.akif.tapik.common.plugin

internal fun String.kotlinCodeMask(): BooleanArray {
    val code = BooleanArray(length)
    var index = 0
    while (index < length) {
        when {
            startsWith("//", index) -> index = lineCommentEnd(index + 2)
            startsWith("/*", index) -> index = blockCommentEnd(index + 2)
            startsWith("\"\"\"", index) -> index = rawStringEnd(index + 3)
            this[index] == '"' -> index = stringEnd(index + 1)
            this[index] == '\'' -> index = characterEnd(index + 1)
            else -> {
                code[index] = true
                index++
            }
        }
    }
    return code
}

private fun String.lineCommentEnd(start: Int): Int {
    val newline = indexOf('\n', start)
    return if (newline < 0) length else newline
}

private fun String.blockCommentEnd(start: Int): Int {
    var depth = 1
    var index = start
    while (index < length && depth > 0) {
        when {
            startsWith("/*", index) -> {
                depth++
                index += 2
            }
            startsWith("*/", index) -> {
                depth--
                index += 2
            }
            else -> index++
        }
    }
    return index
}

/** Returns the index after a raw string whose content starts at [start]; extra closing quotes belong to it. */
private fun String.rawStringEnd(start: Int): Int {
    var index = start
    while (index < length) {
        when {
            startsWith("\"\"\"", index) -> {
                index += 3
                while (index < length && this[index] == '"') index++
                return index
            }
            startsWith("${'$'}{", index) -> index = templateEnd(index + 2)
            else -> index++
        }
    }
    return index
}

/** Returns the index after a quoted string whose content starts at [start]. */
private fun String.stringEnd(start: Int): Int {
    var index = start
    while (index < length) {
        when {
            this[index] == '\\' -> index += 2
            this[index] == '"' -> return index + 1
            startsWith("${'$'}{", index) -> index = templateEnd(index + 2)
            else -> index++
        }
    }
    return length
}

/** Returns the index after a character literal whose content starts at [start]. */
private fun String.characterEnd(start: Int): Int {
    var index = start
    while (index < length) {
        when (this[index]) {
            '\\' -> index += 2
            '\'' -> return index + 1
            else -> index++
        }
    }
    return length
}

/**
 * Returns the index after a string template expression whose content starts at [start].
 *
 * The expression is part of its string, so the mask leaves it out of code. Its braces, nested strings, character
 * literals, and comments are tracked so that none of them ends the expression or the enclosing string early.
 */
private fun String.templateEnd(start: Int): Int {
    var depth = 1
    var index = start
    while (index < length) {
        when {
            startsWith("//", index) -> index = lineCommentEnd(index + 2)
            startsWith("/*", index) -> index = blockCommentEnd(index + 2)
            startsWith("\"\"\"", index) -> index = rawStringEnd(index + 3)
            this[index] == '"' -> index = stringEnd(index + 1)
            this[index] == '\'' -> index = characterEnd(index + 1)
            this[index] == '{' -> {
                depth++
                index++
            }
            this[index] == '}' -> {
                index++
                if (--depth == 0) return index
            }
            else -> index++
        }
    }
    return length
}

internal fun BooleanArray.containsOnlyCode(range: IntRange): Boolean = range.all { index -> this[index] }
