package dev.akif.tapik.target.spring.restclient

import dev.akif.tapik.Default
import dev.akif.tapik.Fixed
import dev.akif.tapik.Optional
import dev.akif.tapik.Required
import dev.akif.tapik.common.client.ClientEndpointModel
import dev.akif.tapik.common.client.ClientFixedOutputHeader
import dev.akif.tapik.common.client.ClientOutput
import dev.akif.tapik.common.client.ClientOutputHeader
import dev.akif.tapik.common.client.clientApiModel
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.kotlinString
import dev.akif.tapik.common.plugin.optimizeKotlinImports

internal class RestClientGenerator(
    private val packageName: String,
    private val clientName: String
) {
    fun generate(compiled: CompiledApi): String {
        val model = clientApiModel(compiled, "Spring RestClient")
        return buildString {
            appendLine("package $packageName")
            appendLine()
            if (model.endpoints.any { endpoint -> endpoint.outputs.any { output -> output.bodies.isNotEmpty() } }) {
                appendLine("import dev.akif.tapik.target.spring.restclient.decodeResponseBody")
            }
            if (model.endpoints.any { endpoint -> endpoint.outputs.any { output -> output.headers.isNotEmpty() } }) {
                appendLine("import dev.akif.tapik.target.spring.restclient.decodeResponseHeader")
            }
            if (model.endpoints.any { endpoint ->
                    endpoint.outputs.any { output -> output.fixedHeaders.isNotEmpty() }
                }
            ) {
                appendLine("import dev.akif.tapik.target.spring.restclient.requireFixedResponseHeader")
            }
            if (model.endpoints.isNotEmpty()) {
                appendLine("import dev.akif.tapik.target.spring.restclient.selectResponseBodyMediaType")
                appendLine("import dev.akif.tapik.target.spring.restclient.restClientUri")
            }
            appendLine()
            appendLine("public interface $clientName {")
            appendLine("    public val ${model.apiProperty}: ${model.apiType}")
            model.apiDefault?.let { default -> appendLine("        get() = $default") }
            appendLine()
            appendLine(
                "    public val restClientTransport: dev.akif.tapik.target.spring.restclient.RestClientTransport"
            )
            model.endpoints.forEach { endpoint ->
                appendLine()
                appendMethod(endpoint)
            }
            append('}')
        }.optimizeKotlinImports(packageName)
    }
}

private fun StringBuilder.appendMethod(endpoint: ClientEndpointModel) {
    endpoint.summary?.let { summary ->
        appendLine("    /** ${summary.replace("*/", "*&#47;").replace("/*", "&#47;*")} */")
    }
    if (endpoint.parameters.isEmpty()) {
        appendLine("    public fun ${endpoint.methodName}(): ${endpoint.responseName} {")
    } else {
        appendLine("    public fun ${endpoint.methodName}(")
        endpoint.parameters.forEachIndexed { index, parameter ->
            val default = parameter.defaultExpression?.let { expression -> " = $expression" }.orEmpty()
            val suffix = if (index == endpoint.parameters.lastIndex) "" else ","
            appendLine("        ${parameter.name}: ${parameter.type}$default$suffix")
        }
        appendLine("    ): ${endpoint.responseName} {")
    }
    appendLine("        val ${endpoint.localNames.endpoint} = ${endpoint.endpointAccess}")
    appendLine("        val ${endpoint.localNames.response} =")
    appendLine("            this.restClientTransport.exchange(")
    appendLine("                method = ${endpoint.localNames.endpoint}.method,")
    appendUri(endpoint)
    appendLine(",")
    appendHeaders(endpoint)
    appendLine(",")
    appendRequestBodyArgument(endpoint.body)
    appendLine()
    appendLine("            )")
    appendLine()
    appendLine("        return when {")
    endpoint.outputs.forEach { output -> appendOutput(endpoint, output) }
    appendLine(
        "            else -> kotlin.error(\"Unexpected status \" + ${endpoint.localNames.response}.status.code + " +
            " for ${endpoint.id}".kotlinString() + ")"
    )
    appendLine("        }")
    appendLine("    }")
}

private fun StringBuilder.appendUri(endpoint: ClientEndpointModel) {
    appendLine("                uri = { ${endpoint.localNames.uriBuilder} ->")
    appendLine("                    restClientUri(")
    appendLine("                        builder = ${endpoint.localNames.uriBuilder},")
    append("                        uri = ${endpoint.localNames.endpoint}.uri")
    if (endpoint.paths.isNotEmpty()) {
        appendLine(",")
        appendLine("                        pathValues = mapOf(")
        endpoint.paths.forEachIndexed { index, path ->
            val suffix = if (index == endpoint.paths.lastIndex) "" else ","
            appendLine(
                "                            ${path.wireName.kotlinString()} to ${path.definitionAccess}.format.encode(${path.name})$suffix"
            )
        }
        append("                        )")
    }
    if (endpoint.queries.isNotEmpty()) {
        appendLine(",")
        appendLine("                        queryValues = buildMap {")
        endpoint.queries.forEach { query ->
            val optional = query.presence === Optional
            val value = if (optional) "value" else query.name
            val encoded = "${query.definitionAccess}.format.encode($value)"
            val values = if (query.repeated) encoded else "listOf($encoded)"
            val put = "put(${query.wireName.kotlinString()}, $values)"
            if (optional) {
                appendLine("                            ${query.name}?.let { value -> $put }")
            } else {
                appendLine("                            $put")
            }
        }
        append("                        }")
    }
    appendLine()
    appendLine("                    )")
    append("                }")
}

private fun StringBuilder.appendHeaders(endpoint: ClientEndpointModel) {
    if (endpoint.headers.isEmpty()) {
        append("                headers = emptyMap()")
        return
    }
    appendLine("                headers = buildMap {")
    endpoint.headers.forEach { header ->
        val valueExpression =
            when (header.presence) {
                is Fixed<*> -> "${header.definitionAccess}.presence.value"
                else -> requireNotNull(header.name)
            }
        if (header.presence === Optional) {
            appendLine(
                "                    $valueExpression?.let { value -> put(${header.wireName.kotlinString()}, listOf(${header.definitionAccess}.format.encode(value))) }"
            )
        } else {
            appendLine(
                "                    put(${header.wireName.kotlinString()}, listOf(${header.definitionAccess}.format.encode($valueExpression)))"
            )
        }
    }
    append("                }")
}

private fun StringBuilder.appendOutput(
    endpoint: ClientEndpointModel,
    output: ClientOutput
) {
    appendLine("            ${output.definitionAccess}.matcher.matches(${endpoint.localNames.response}.status) -> {")
    output.fixedHeaders.forEach { header -> appendFixedHeader(endpoint, header) }
    if (output.bodies.isNotEmpty()) {
        appendDecodedBody(endpoint, output)
    } else if (output.allowsNoBody) {
        appendLine("                ${output.bodyMediaTypeSelection(endpoint)}")
    }
    output.headers.forEach { header -> appendDecodedHeader(endpoint, header) }
    val arguments =
        buildList {
            if (output.carriesStatus) add("${endpoint.localNames.response}.status")
            if (output.bodies.isNotEmpty()) add(endpoint.localNames.body)
            addAll(output.headers.map(ClientOutputHeader::name))
        }
    val construction =
        if (arguments.isEmpty()) {
            "${endpoint.responseName}.${output.variantName}"
        } else {
            "${endpoint.responseName}.${output.variantName}(${arguments.joinToString()})"
        }
    appendLine("                $construction")
    appendLine("            }")
}

private fun StringBuilder.appendFixedHeader(
    endpoint: ClientEndpointModel,
    header: ClientFixedOutputHeader
) {
    appendLine("                requireFixedResponseHeader(")
    appendLine("                    response = ${endpoint.localNames.response},")
    appendLine("                    name = ${header.wireName.kotlinString()},")
    appendLine("                    format = ${header.definitionAccess}.format,")
    appendLine("                    expected = ${header.definitionAccess}.presence.value,")
    appendLine("                    endpointId = ${endpoint.id.kotlinString()}")
    appendLine("                )")
}

private fun StringBuilder.appendDecodedBody(
    endpoint: ClientEndpointModel,
    output: ClientOutput
) {
    val selection = output.bodyMediaTypeSelection(endpoint)
    if (output.bodies.size == 1) {
        val body = output.bodies.single()
        if (output.allowsNoBody) {
            appendLine("                val ${endpoint.localNames.body} =")
            appendLine("                    if ($selection == null) {")
            appendLine("                        null")
            appendLine("                    } else {")
            appendLine(
                "                        decodeResponseBody(${body.definitionAccess}.format, ${endpoint.localNames.response}.body, ${endpoint.id.kotlinString()})"
            )
            appendLine("                    }")
        } else {
            appendLine("                $selection")
            appendLine(
                "                val ${endpoint.localNames.body} = decodeResponseBody(${body.definitionAccess}.format, ${endpoint.localNames.response}.body, ${endpoint.id.kotlinString()})"
            )
        }
        return
    }

    appendLine("                val ${endpoint.localNames.body} =")
    appendLine("                    when ($selection) {")
    output.bodies.forEach { body ->
        appendLine(
            "                        ${body.definitionAccess}.mediaType -> decodeResponseBody(${body.definitionAccess}.format, ${endpoint.localNames.response}.body, ${endpoint.id.kotlinString()})"
        )
    }
    if (output.allowsNoBody) appendLine("                        null -> null")
    val mediaType = "${endpoint.localNames.response}.mediaType"
    val suffix = " for ${endpoint.id}".kotlinString()
    val message = "\"Unexpected response media type \" + $mediaType + $suffix"
    appendLine("                        else -> kotlin.error($message)")
    appendLine("                    }")
}

private fun ClientOutput.bodyMediaTypeSelection(endpoint: ClientEndpointModel): String {
    val offered =
        if (bodies.isEmpty()) {
            "kotlin.collections.emptyList()"
        } else {
            bodies.joinToString(
                prefix = "kotlin.collections.listOf(",
                postfix = ")"
            ) { body -> "${body.definitionAccess}.mediaType" }
        }
    return "selectResponseBodyMediaType(" +
        "response = ${endpoint.localNames.response}, offered = $offered, allowsNoBody = $allowsNoBody, " +
        "endpointId = ${endpoint.id.kotlinString()}" +
        (if (bodies.isEmpty() && declaresContentType) ", declaresContentType = true" else "") + ")"
}

private fun StringBuilder.appendDecodedHeader(
    endpoint: ClientEndpointModel,
    header: ClientOutputHeader
) {
    val raw =
        "${endpoint.localNames.response}.headers.entries.firstOrNull { (name, _) -> name.equals(${header.wireName.kotlinString()}, ignoreCase = true) }?.value?.firstOrNull()"
    when (header.presence) {
        Required ->
            appendLine(
                "                val ${header.name} = decodeResponseHeader(${header.definitionAccess}.format, $raw ?: kotlin.error(${"Missing response header ${header.wireName} for ${endpoint.id}".kotlinString()}), ${endpoint.id.kotlinString()})"
            )
        Optional ->
            appendLine(
                "                val ${header.name} = $raw?.let { value -> decodeResponseHeader(${header.definitionAccess}.format, value, ${endpoint.id.kotlinString()}) }"
            )
        is Default<*> ->
            appendLine(
                "                val ${header.name} = $raw?.let { value -> decodeResponseHeader(${header.definitionAccess}.format, value, ${endpoint.id.kotlinString()}) } ?: ${header.definitionAccess}.presence.value"
            )
        is Fixed<*> -> Unit
    }
}
