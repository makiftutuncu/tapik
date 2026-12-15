package dev.akif.tapik.target.ktor.client

import dev.akif.tapik.Default
import dev.akif.tapik.Fixed
import dev.akif.tapik.Optional
import dev.akif.tapik.Required
import dev.akif.tapik.common.client.ClientBodyAlternative
import dev.akif.tapik.common.client.ClientEndpointModel
import dev.akif.tapik.common.client.ClientOutput
import dev.akif.tapik.common.client.ClientOutputHeader
import dev.akif.tapik.common.client.ClientRequestBody
import dev.akif.tapik.common.client.clientApiModel
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.kotlinString
import dev.akif.tapik.common.plugin.optimizeKotlinImports
import dev.akif.tapik.common.plugin.uniqueKotlinName

internal class KtorClientGenerator(
    private val packageName: String,
    private val clientName: String
) {
    fun generate(compiled: CompiledApi): String {
        val model = clientApiModel(compiled, "Ktor client")
        val body =
            buildString {
                appendLine("public interface $clientName {")
                appendLine("    public val ${model.apiProperty}: ${model.apiType}")
                appendLine()
                appendLine("    public val httpClient: io.ktor.client.HttpClient")
                model.endpoints.forEach { endpoint ->
                    appendLine()
                    appendMethod(endpoint)
                }
                append('}')
            }
        val methodNames = model.endpoints.map(ClientEndpointModel::methodName).toSet()
        val imported =
            RUNTIME_FUNCTIONS.filter { function -> "$RUNTIME.$function(" in body && function !in methodNames }
        val shortened =
            imported.fold(body) { source, function -> source.replace("$RUNTIME.$function(", "$function(") }
        return buildString {
            appendLine("package $packageName")
            appendLine()
            if (model.endpoints.isNotEmpty()) appendLine("import $RUNTIME.exchangeTapik")
            imported.forEach { function -> appendLine("import $RUNTIME.$function") }
            appendLine()
            append(shortened)
        }.optimizeKotlinImports(packageName)
    }
}

private val RUNTIME_FUNCTIONS: List<String> =
    listOf(
        "decodeOptionalResponseHeader",
        "decodeRequiredResponseHeader",
        "decodeResponseBody",
        "requireFixedResponseHeader",
        "selectResponseBodyMediaType",
        "unexpectedStatus"
    )

private const val RUNTIME: String = "dev.akif.tapik.target.ktor.client"

private class LocalNames(
    val endpoint: String,
    val response: String,
    val body: String
)

private fun ClientEndpointModel.localNames(): LocalNames {
    val used = parameters.mapTo(mutableSetOf()) { parameter -> parameter.name }
    outputs.flatMapTo(used) { output -> output.headers.map(ClientOutputHeader::name) }
    return LocalNames(
        endpoint = uniqueKotlinName("endpoint", used),
        response = uniqueKotlinName("response", used),
        body = uniqueKotlinName("decodedBody", used)
    )
}

private fun StringBuilder.appendMethod(endpoint: ClientEndpointModel) {
    val names = endpoint.localNames()
    endpoint.summary?.let { summary -> appendLine("    /** ${summary.replace("*/", "*&#47;")} */") }
    if (endpoint.parameters.isEmpty()) {
        appendLine("    public suspend fun ${endpoint.methodName}(): ${endpoint.responseName} {")
    } else {
        appendLine("    public suspend fun ${endpoint.methodName}(")
        endpoint.parameters.forEachIndexed { index, parameter ->
            val default = parameter.defaultExpression?.let { expression -> " = $expression" }.orEmpty()
            val suffix = if (index == endpoint.parameters.lastIndex) "" else ","
            appendLine("        ${parameter.name}: ${parameter.type}$default$suffix")
        }
        appendLine("    ): ${endpoint.responseName} {")
    }
    appendLine("        val ${names.endpoint} = ${endpoint.endpointAccess}")
    appendLine("        val ${names.response} =")
    appendLine("            httpClient.exchangeTapik(")
    val arguments =
        buildList {
            add("method = ${names.endpoint}.method")
            add("uri = ${names.endpoint}.uri")
            pathValues(endpoint)?.let(::add)
            queryValues(endpoint)?.let(::add)
            headerValues(endpoint)?.let(::add)
            requestBody(endpoint.body)?.let(::add)
        }
    arguments.forEachIndexed { index, argument ->
        val suffix = if (index == arguments.lastIndex) "" else ","
        appendLine("                $argument$suffix")
    }
    appendLine("            )")
    appendLine()
    appendLine("        return when {")
    endpoint.outputs.forEach { output -> appendOutput(endpoint, output, names) }
    appendLine("            else -> $RUNTIME.unexpectedStatus(${names.response}, ${endpoint.id.kotlinString()})")
    appendLine("        }")
    appendLine("    }")
}

private fun pathValues(endpoint: ClientEndpointModel): String? {
    if (endpoint.paths.isEmpty()) return null
    return endpoint.paths.joinToString(
        prefix = "pathValues =\n                    mapOf(\n",
        separator = ",\n",
        postfix = "\n                    )"
    ) { path ->
        "                        ${path.wireName.kotlinString()} to ${path.definitionAccess}.format.encode(${path.name})"
    }
}

private fun queryValues(endpoint: ClientEndpointModel): String? {
    if (endpoint.queries.isEmpty()) return null
    return buildString {
        appendLine("queryValues =")
        appendLine("                    buildMap {")
        endpoint.queries.forEach { query ->
            val optional = query.presence === Optional
            val value = if (optional) "value" else query.name
            val encoded = "${query.definitionAccess}.format.encode($value)"
            val put = "put(${query.wireName.kotlinString()}, ${if (query.repeated) encoded else "listOf($encoded)"})"
            if (optional) {
                appendLine("                        ${query.name}?.let { value -> $put }")
            } else {
                appendLine("                        $put")
            }
        }
        append("                    }")
    }
}

private fun headerValues(endpoint: ClientEndpointModel): String? {
    if (endpoint.headers.isEmpty()) return null
    return buildString {
        appendLine("headers =")
        appendLine("                    buildMap {")
        endpoint.headers.forEach { header ->
            val wireName = header.wireName.kotlinString()
            when (header.presence) {
                is Fixed<*> ->
                    appendLine(
                        "                        put($wireName, listOf(${header.definitionAccess}.format.encode(" +
                            "${header.definitionAccess}.presence.value)))"
                    )
                Optional ->
                    appendLine(
                        "                        ${header.name}?.let { value -> " +
                            "put($wireName, listOf(${header.definitionAccess}.format.encode(value))) }"
                    )
                else ->
                    appendLine(
                        "                        put($wireName, listOf(${header.definitionAccess}.format.encode(${header.name})))"
                    )
            }
        }
        append("                    }")
    }
}

private fun requestBody(body: ClientRequestBody?): String? {
    if (body == null) return null
    val choiceTypeName = body.choiceTypeName
    if (choiceTypeName == null) {
        val alternative = body.alternatives.single()
        return if (body.optional) {
            "body = ${body.name}?.let { value -> ${alternative.encoded("value")} }"
        } else {
            "body = ${alternative.encoded(body.name)}"
        }
    }
    return buildString {
        appendLine("body =")
        if (body.optional) {
            appendLine("                    ${body.name}?.let { requestBody ->")
            appendLine("                        when (requestBody) {")
            body.alternatives.forEach { alternative ->
                appendLine(
                    "                            is $choiceTypeName.${alternative.variantName} -> " +
                        alternative.encoded("requestBody.body")
                )
            }
            appendLine("                        }")
            append("                    }")
        } else {
            appendLine("                    when (${body.name}) {")
            body.alternatives.forEach { alternative ->
                appendLine(
                    "                        is $choiceTypeName.${alternative.variantName} -> " +
                        alternative.encoded("${body.name}.body")
                )
            }
            append("                    }")
        }
    }
}

private fun ClientBodyAlternative.encoded(value: String): String =
    "$definitionAccess.mediaType to $definitionAccess.format.encode($value)"

private fun StringBuilder.appendOutput(
    endpoint: ClientEndpointModel,
    output: ClientOutput,
    names: LocalNames
) {
    val id = endpoint.id.kotlinString()
    val response = names.response
    appendLine("            ${output.definitionAccess}.matcher.matches($response.status) -> {")
    output.fixedHeaders.forEach { header ->
        appendLine("                $RUNTIME.requireFixedResponseHeader(")
        appendLine("                    response = $response,")
        appendLine("                    name = ${header.wireName.kotlinString()},")
        appendLine("                    format = ${header.definitionAccess}.format,")
        appendLine("                    expected = ${header.definitionAccess}.presence.value,")
        appendLine("                    endpointId = $id")
        appendLine("                )")
    }
    val selection =
        "$RUNTIME.selectResponseBodyMediaType(" +
            "response = $response, offered = ${output.offered()}, allowsNoBody = ${output.allowsNoBody}, endpointId = $id)"
    val decode = { access: String -> "$RUNTIME.decodeResponseBody($access.format, $response, $id)" }
    when {
        output.bodies.isEmpty() -> appendLine("                $selection")
        output.bodies.size == 1 && !output.allowsNoBody -> {
            appendLine("                $selection")
            appendLine("                val ${names.body} = ${decode(output.bodies.single().definitionAccess)}")
        }
        output.bodies.size == 1 -> {
            appendLine("                val ${names.body} =")
            appendLine("                    if ($selection == null) {")
            appendLine("                        null")
            appendLine("                    } else {")
            appendLine("                        ${decode(output.bodies.single().definitionAccess)}")
            appendLine("                    }")
        }
        else -> {
            appendLine("                val ${names.body} =")
            appendLine("                    when ($selection) {")
            output.bodies.forEach { body ->
                appendLine(
                    "                        ${body.definitionAccess}.mediaType -> ${decode(body.definitionAccess)}"
                )
            }
            if (output.allowsNoBody) appendLine("                        null -> null")
            appendLine(
                "                        else -> kotlin.error(\"Unexpected response media type \${$response.contentType} for ${endpoint.id}\")"
            )
            appendLine("                    }")
        }
    }
    output.headers.forEach { header ->
        val arguments = "${header.definitionAccess}.format, $response, ${header.wireName.kotlinString()}, $id"
        val expression =
            when (header.presence) {
                Required -> "$RUNTIME.decodeRequiredResponseHeader($arguments)"
                Optional -> "$RUNTIME.decodeOptionalResponseHeader($arguments)"
                is Default<*> ->
                    "$RUNTIME.decodeOptionalResponseHeader($arguments) ?: ${header.definitionAccess}.presence.value"
                is Fixed<*> -> error("Fixed output headers are not response fields")
            }
        appendLine("                val ${header.name} = $expression")
    }
    val constructorArguments =
        buildList {
            if (output.carriesStatus) add("$response.status")
            if (output.bodies.isNotEmpty()) add(names.body)
            addAll(output.headers.map(ClientOutputHeader::name))
        }
    val variant = "${endpoint.responseName}.${output.variantName}"
    appendLine(
        "                " +
            if (constructorArguments.isEmpty()) variant else "$variant(${constructorArguments.joinToString()})"
    )
    appendLine("            }")
}

private fun ClientOutput.offered(): String =
    if (bodies.isEmpty()) {
        "kotlin.collections.emptyList()"
    } else {
        bodies.joinToString(
            prefix = "kotlin.collections.listOf(",
            postfix = ")"
        ) { body -> "${body.definitionAccess}.mediaType" }
    }
