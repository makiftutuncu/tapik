package dev.akif.tapik.target.typescript.fetch

import dev.akif.tapik.*

/**
 * Collects the named schemas reached by one execution and renders TypeScript types for schemas.
 *
 * Named schemas become declarations in `models.ts`, referenced by [MODELS_NAMESPACE] from API files; unnamed schemas
 * render inline.
 */
internal class TypeScriptModels {
    private val declarations = linkedMapOf<String, NamedModel>()
    private val references = linkedSetOf<String>()
    private val active = mutableSetOf<String>()

    /** Exported model names in first-use order. */
    val names: Set<String>
        get() = declarations.keys

    /**
     * Returns the TypeScript type of [schema] as used from an API file.
     *
     * @param context description of where the schema occurs, used in diagnostics.
     */
    fun type(
        schema: Schema,
        context: String
    ): String = render(schema, context, qualifier = "$MODELS_NAMESPACE.")

    /** Fails when a reference names no collected model. */
    fun requireResolvedReferences() {
        val unresolved = references - declarations.keys
        require(unresolved.isEmpty()) {
            "$TARGET_NAME schemas contain unresolved references: ${unresolved.joinToString()}"
        }
    }

    /** Renders `models.ts`. */
    fun source(): String =
        buildString {
            appendLine(GENERATED_HEADER)
            declarations.values.forEach { model ->
                appendLine()
                append(model.declaration)
            }
        }

    private fun render(
        schema: Schema,
        context: String,
        qualifier: String
    ): String {
        if (schema is ReferenceSchema) {
            val name = modelName(schema.reference)
            references += name
            return qualifier + name
        }
        val schemaName = schema.name ?: return inline(schema, context, qualifier)
        val name = modelName(schemaName)
        if (name in active) return qualifier + name
        val existing = declarations[name]
        active += name
        val candidate = declaration(name, schema, context)
        active -= name
        if (existing == null) {
            declarations[name] = NamedModel(schemaName, candidate)
        } else {
            require(existing.declaration == candidate) {
                "$TARGET_NAME model name '$name' is used by different schemas '${existing.schemaName}' and " +
                    "'$schemaName' ($context)"
            }
        }
        return qualifier + name
    }

    private fun declaration(
        name: String,
        schema: Schema,
        context: String
    ): String =
        if (schema is ObjectSchema) {
            "export interface $name ${objectType(schema, context, qualifier = "", indent = "")}\n"
        } else {
            "export type $name = ${inline(schema, context, qualifier = "")};\n"
        }

    private fun inline(
        schema: Schema,
        context: String,
        qualifier: String
    ): String =
        when (schema) {
            is ScalarSchema ->
                when (schema.type) {
                    SchemaType.STRING -> "string"
                    SchemaType.INTEGER, SchemaType.NUMBER -> "number"
                    SchemaType.BOOLEAN -> "boolean"
                }
            is EnumSchema -> schema.values.joinToString(" | ") { value -> value.typeScriptString() }
            is ArraySchema -> arrayType(render(schema.items, context, qualifier))
            is MapSchema -> {
                val values = render(schema.values, context, qualifier)
                when (val keys = schema.keys) {
                    is EnumSchema -> "Partial<Record<${render(keys, context, qualifier)}, $values>>"
                    else -> "Record<string, $values>"
                }
            }
            is NullableSchema -> "${render(schema.schema, context, qualifier)} | null"
            is ObjectSchema -> objectType(schema, context, qualifier, indent = "")
            is UnionSchema ->
                schema.alternatives.joinToString(" | ") { alternative -> render(alternative, context, qualifier) }
            is ReferenceSchema -> render(schema, context, qualifier)
        }

    private fun objectType(
        schema: ObjectSchema,
        context: String,
        qualifier: String,
        indent: String
    ): String {
        if (schema.properties.isEmpty()) return "{}"
        return buildString {
            appendLine("{")
            schema.properties.forEach { (name, property) ->
                if (property.deprecated) appendLine("$indent  /** @deprecated */")
                val optional = if (property.required) "" else "?"
                val type = render(property.schema, context, qualifier)
                appendLine("$indent  ${name.typeScriptPropertyKey()}$optional: $type;")
            }
            append("$indent}")
        }
    }

    private class NamedModel(
        val schemaName: String,
        val declaration: String
    )
}

/** Returns a TypeScript identifier for the final dot-separated part of [schemaName]. */
internal fun modelName(schemaName: String): String = schemaName.substringAfterLast('.').typeScriptIdentifier()

/** Returns this string as a valid TypeScript identifier, replacing other characters with `_`. */
internal fun String.typeScriptIdentifier(): String {
    val replaced = map { character -> if (character.isIdentifierPart()) character else '_' }.joinToString("")
    val identifier = if (replaced.isEmpty() || replaced.first().isDigit()) "_$replaced" else replaced
    return if (identifier in RESERVED_TYPE_NAMES) "${identifier}_" else identifier
}

/** Renders this string as a double-quoted TypeScript string literal. */
internal fun String.typeScriptString(): String =
    buildString {
        append('"')
        this@typeScriptString.forEach { character ->
            when {
                character == '"' -> append("\\\"")
                character == '\\' -> append("\\\\")
                character == '\n' -> append("\\n")
                character == '\r' -> append("\\r")
                character == '\t' -> append("\\t")
                character < ' ' || character == '\u2028' || character == '\u2029' ->
                    append("\\u").append(character.code.toString(16).padStart(4, '0'))
                else -> append(character)
            }
        }
        append('"')
    }

/** Renders this property name bare when it is an identifier, and quoted otherwise. */
internal fun String.typeScriptPropertyKey(): String =
    if (isNotEmpty() && !first().isDigit() && all { character -> character.isIdentifierPart() }) {
        this
    } else {
        typeScriptString()
    }

private fun Char.isIdentifierPart(): Boolean =
    this in 'A'..'Z' || this in 'a'..'z' || this in '0'..'9' || this == '_' || this == '$'

private fun arrayType(items: String): String =
    if (items.all { character -> character.isIdentifierPart() || character == '.' }) "$items[]" else "Array<$items>"

/** Namespace under which API files import `models.ts`. */
internal const val MODELS_NAMESPACE: String = "models"

/** First line of every generated file. */
internal const val GENERATED_HEADER: String = "// Generated by tapik. Do not edit."

private val RESERVED_TYPE_NAMES: Set<String> =
    setOf(
        "any",
        "bigint",
        "boolean",
        "never",
        "null",
        "number",
        "object",
        "string",
        "symbol",
        "undefined",
        "unknown",
        "void",
        "Array",
        "Partial",
        "Record",
        "break",
        "case",
        "catch",
        "class",
        "const",
        "continue",
        "debugger",
        "default",
        "delete",
        "do",
        "else",
        "enum",
        "export",
        "extends",
        "false",
        "finally",
        "for",
        "function",
        "if",
        "import",
        "in",
        "instanceof",
        "new",
        "return",
        "super",
        "switch",
        "this",
        "throw",
        "true",
        "try",
        "typeof",
        "var",
        "while",
        "with"
    )
