package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.Default
import dev.akif.tapik.Fixed
import dev.akif.tapik.Optional
import dev.akif.tapik.Required
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.kotlinString
import dev.akif.tapik.common.plugin.optimizeKotlinImports
import dev.akif.tapik.common.server.ServerEndpointModel
import dev.akif.tapik.common.server.ServerOutput
import dev.akif.tapik.common.server.ServerRequestBody
import dev.akif.tapik.common.server.ServerWireParameter

internal class KtorServerGenerator(
    private val packageName: String,
    private val serverName: String,
    private val routesName: String
) {
    fun generate(compiled: CompiledApi): String {
        val model = ktorApiModel(compiled, packageName, serverName, routesName)
        val endpoints = model.server.endpoints
        return buildString {
            appendLine("package ${model.packageName}")
            appendLine()
            appendRuntimeImports(endpoints)
            appendLine()
            appendLine("public interface ${model.serverName} {")
            appendLine("    public val ${model.server.apiProperty}: ${model.server.apiType}")
            endpoints.forEach { endpoint ->
                appendLine()
                appendHandler(endpoint)
            }
            appendLine("}")
            appendLine()
            appendLine("public fun io.ktor.server.routing.Route.${model.routesName}(handler: ${model.serverName}) {")
            model.endpoints.forEachIndexed { index, endpoint ->
                if (index > 0) appendLine()
                appendLine("    route(${endpoint.ktorPath.kotlinString()}, ${endpoint.ktorMethod}) {")
                appendLine("        handle { ${endpoint.adapterName}(handler, call) }")
                appendLine("    }")
            }
            appendLine("}")
            model.endpoints.forEach { endpoint ->
                appendLine()
                appendAdapter(model, endpoint)
            }
        }.trimEnd('\n').optimizeKotlinImports(model.packageName)
    }
}

private fun StringBuilder.appendRuntimeImports(endpoints: List<ServerEndpointModel>) {
    val imports = sortedSetOf("dev.akif.tapik.target.ktor.server.handleTapikCall", "io.ktor.server.routing.route")
    if (endpoints.isNotEmpty()) imports += "dev.akif.tapik.target.ktor.server.respondTapik"
    if (endpoints.any { endpoint -> endpoint.outputs.any { output -> output.bodies.isNotEmpty() } }) {
        imports += "dev.akif.tapik.common.server.selectResponseMediaType"
        imports += "dev.akif.tapik.target.ktor.server.ktorNotAcceptable"
    }
    if (endpoints.any { endpoint ->
            endpoint.paths.isNotEmpty() ||
                endpoint.queries.isNotEmpty() ||
                endpoint.headers.isNotEmpty() ||
                endpoint.body != null
        }
    ) {
        imports += "dev.akif.tapik.target.ktor.server.decodeRequest"
    }
    if (endpoints.any { endpoint -> endpoint.wireParameters().any { parameter -> parameter.isRequiredOnWire() } }) {
        imports += "dev.akif.tapik.target.ktor.server.requireKtorInput"
    }
    if (endpoints.any { endpoint -> endpoint.headers.any { header -> header.presence is Fixed<*> } }) {
        imports += "dev.akif.tapik.target.ktor.server.ktorBadRequest"
    }
    if (endpoints.any { endpoint -> endpoint.body != null }) {
        imports += "dev.akif.tapik.common.server.matchesRequestMediaType"
        imports += "dev.akif.tapik.target.ktor.server.ktorUnsupportedMediaType"
        imports += "dev.akif.tapik.target.ktor.server.receiveTapikBody"
    }
    imports.forEach { import -> appendLine("import $import") }
}

private fun ServerEndpointModel.wireParameters(): List<ServerWireParameter> = paths + queries + headers

private fun ServerWireParameter.isRequiredOnWire(): Boolean =
    !remaining && (presence === Required || presence is Fixed<*>)

private fun StringBuilder.appendHandler(endpoint: ServerEndpointModel) {
    endpoint.summary?.let { summary -> appendLine("    /** ${summary.replace("*/", "*&#47;")} */") }
    if (endpoint.handlerParameters.isEmpty()) {
        appendLine("    public suspend fun ${endpoint.handlerName}(): ${endpoint.responseName}")
        return
    }
    appendLine("    public suspend fun ${endpoint.handlerName}(")
    endpoint.handlerParameters.forEachIndexed { index, parameter ->
        val default = parameter.defaultExpression?.let { expression -> " = $expression" }.orEmpty()
        val suffix = if (index == endpoint.handlerParameters.lastIndex) "" else ","
        appendLine("        ${parameter.name}: ${parameter.type}$default$suffix")
    }
    appendLine("    ): ${endpoint.responseName}")
}

private fun StringBuilder.appendAdapter(
    model: KtorApiModel,
    ktor: KtorEndpointModel
) {
    val endpoint = ktor.server
    val call = ktor.callLocal
    appendLine("private suspend fun ${ktor.adapterName}(")
    appendLine("    ${ktor.handlerLocal}: ${model.serverName},")
    appendLine("    $call: io.ktor.server.application.ApplicationCall")
    appendLine(") = handleTapikCall($call) {")
    appendLine(
        "    val ${model.server.apiProperty}: ${model.server.apiType} = ${ktor.handlerLocal}.${model.server.apiProperty}"
    )
    endpoint.paths.forEach { parameter -> appendRawParameter(endpoint, parameter, "path", "$call.parameters") }
    endpoint.queries.forEach { parameter ->
        appendRawParameter(endpoint, parameter, "query", "$call.request.queryParameters")
    }
    endpoint.headers.forEach { parameter -> appendRawParameter(endpoint, parameter, "header", "$call.request.headers") }
    endpoint.body?.let { body ->
        appendLine("    val ${body.contentTypeName} = $call.request.headers[io.ktor.http.HttpHeaders.ContentType]")
        appendLine("    val ${body.rawName} = $call.receiveTapikBody()")
    }
    endpoint.acceptName?.let { accept ->
        appendLine("    val $accept = $call.request.headers[io.ktor.http.HttpHeaders.Accept]")
    }
    endpoint.paths.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "path") }
    endpoint.queries.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "query") }
    endpoint.headers.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "header") }
    endpoint.body?.let { body -> appendDecodedBody(endpoint, body) }
    appendLine("    val ${ktor.responseLocal} =")
    if (endpoint.handlerParameters.isEmpty()) {
        appendLine("        ${ktor.handlerLocal}.${endpoint.handlerName}()")
    } else {
        appendLine("        ${ktor.handlerLocal}.${endpoint.handlerName}(")
        endpoint.handlerParameters.forEachIndexed { index, parameter ->
            val suffix = if (index == endpoint.handlerParameters.lastIndex) "" else ","
            appendLine("            ${parameter.name} = ${parameter.name}$suffix")
        }
        appendLine("        )")
    }
    appendLine()
    appendLine("    when (${ktor.responseLocal}) {")
    endpoint.outputs.forEach { output -> appendEncodedOutput(ktor, output) }
    appendLine("    }")
    appendLine("}")
}

private fun StringBuilder.appendRawParameter(
    endpoint: ServerEndpointModel,
    parameter: ServerWireParameter,
    kind: String,
    source: String
) {
    val name = parameter.wireName.kotlinString()
    val raw =
        when {
            parameter.remaining -> "$source.getAll($name).orEmpty().joinToString(\"/\")"
            parameter.repeated -> "$source.getAll($name)"
            else -> "$source[$name]"
        }
    val value =
        if (parameter.isRequiredOnWire()) {
            "requireKtorInput($raw, ${endpoint.id.kotlinString()}, ${kind.kotlinString()}, $name)"
        } else {
            raw
        }
    appendLine("    val ${parameter.rawName} = $value")
}

private fun StringBuilder.appendDecodedParameter(
    endpoint: ServerEndpointModel,
    parameter: ServerWireParameter,
    kind: String
) {
    val location = "${endpoint.id} $kind ${parameter.wireName}".kotlinString()
    val decodedParameter = parameter.decodeExpression(parameter.rawName, location)
    val decodedRaw = parameter.decodeExpression("raw", location)
    when (parameter.presence) {
        Required -> appendLine("    val ${parameter.name} = $decodedParameter")
        Optional -> appendLine("    val ${parameter.name} = ${parameter.rawName}?.let { raw -> $decodedRaw }")
        is Default<*> ->
            appendLine(
                "    val ${parameter.name} = ${parameter.rawName}?.let { raw -> $decodedRaw } ?: ${parameter.definitionAccess}.presence.value"
            )
        is Fixed<*> -> {
            appendLine("    val ${parameter.name} = $decodedParameter")
            appendLine("    if (${parameter.name} != ${parameter.definitionAccess}.presence.value) {")
            appendLine(
                "        ktorBadRequest(${"${endpoint.id} $kind ${parameter.wireName} does not match its fixed value".kotlinString()})"
            )
            appendLine("    }")
        }
    }
}

private fun ServerWireParameter.decodeExpression(
    rawExpression: String,
    location: String
): String = "decodeRequest($definitionAccess.format, $rawExpression, $location)"

private fun StringBuilder.appendDecodedBody(
    endpoint: ServerEndpointModel,
    body: ServerRequestBody
) {
    val location = "${endpoint.id} body".kotlinString()
    appendLine("    val ${body.name} =")
    if (body.optional) {
        appendLine("        if (${body.contentTypeName} == null && ${body.rawName}.isEmpty()) {")
        appendLine("            null")
        appendLine("        } else {")
        appendBodySelection(endpoint, body, location, indentation = "            ")
        appendLine("        }")
    } else {
        appendBodySelection(endpoint, body, location, indentation = "        ")
    }
}

private fun StringBuilder.appendBodySelection(
    endpoint: ServerEndpointModel,
    body: ServerRequestBody,
    location: String,
    indentation: String
) {
    appendLine("${indentation}when {")
    body.alternatives.forEach { alternative ->
        appendLine(
            "$indentation    matchesRequestMediaType(${body.contentTypeName}, ${alternative.definitionAccess}.mediaType) -> decodeRequest(${alternative.definitionAccess}.format, ${body.rawName}, $location)"
        )
    }
    appendLine(
        "$indentation    else -> ktorUnsupportedMediaType(${body.contentTypeName}, ${endpoint.id.kotlinString()})"
    )
    appendLine("$indentation}")
}

private fun StringBuilder.appendEncodedOutput(
    ktor: KtorEndpointModel,
    output: ServerOutput
) {
    val endpoint = ktor.server
    val response = ktor.responseLocal
    appendLine("        is ${endpoint.responseName}.${output.variantName} -> {")
    if (output.statusCode == null) {
        appendLine("            require(${output.definitionAccess}.matcher.matches($response.status)) {")
        appendLine(
            "                \"Status \${$response.status.code} does not match ${endpoint.id} output ${output.variantName}\""
        )
        appendLine("            }")
    }
    if (output.headers.isEmpty()) {
        appendLine(
            "            val ${ktor.headersLocal} = kotlin.collections.emptyMap<kotlin.String, kotlin.collections.List<kotlin.String>>()"
        )
    } else {
        appendLine("            val ${ktor.headersLocal} = buildMap {")
        output.headers.forEach { header ->
            val value =
                when (header.presence) {
                    is Fixed<*> -> "${header.definitionAccess}.presence.value"
                    is Default<*> ->
                        "$response.${requireNotNull(header.name)} ?: ${header.definitionAccess}.presence.value"
                    Required, Optional -> "$response.${requireNotNull(header.name)}"
                }
            if (header.presence === Optional) {
                appendLine(
                    "                $value?.let { header -> put(${header.wireName.kotlinString()}, listOf(${header.definitionAccess}.format.encode(header))) }"
                )
            } else {
                appendLine(
                    "                put(${header.wireName.kotlinString()}, listOf(${header.definitionAccess}.format.encode($value)))"
                )
            }
        }
        appendLine("            }")
    }
    appendEncodedBody(ktor, output)
    val statusCode = output.statusCode?.toString() ?: "$response.status.code"
    appendLine(
        "            ${ktor.callLocal}.respondTapik($statusCode, ${ktor.headersLocal}, ${ktor.encodedBodyLocal})"
    )
    appendLine("        }")
}

private fun StringBuilder.appendEncodedBody(
    ktor: KtorEndpointModel,
    output: ServerOutput
) {
    val encodedBody = ktor.encodedBodyLocal
    when {
        output.bodies.isEmpty() ->
            appendLine(
                "            val $encodedBody: kotlin.Pair<dev.akif.tapik.MediaType, kotlin.ByteArray>? = null"
            )
        output.allowsNoBody -> {
            appendLine("            val $encodedBody =")
            appendLine("                ${ktor.responseLocal}.body?.let { body ->")
            appendBodyEncoding(ktor, output, "body", "                    ")
            appendLine("                }")
        }
        else -> {
            appendLine("            val $encodedBody =")
            appendBodyEncoding(ktor, output, "${ktor.responseLocal}.body", "                ")
        }
    }
}

private fun StringBuilder.appendBodyEncoding(
    ktor: KtorEndpointModel,
    output: ServerOutput,
    bodyExpression: String,
    indentation: String
) {
    val accept = requireNotNull(ktor.server.acceptName)
    val offered = output.bodies.joinToString { body -> "${body.definitionAccess}.mediaType" }
    appendLine("${indentation}when (selectResponseMediaType($accept, kotlin.collections.listOf($offered))) {")
    output.bodies.forEach { body ->
        appendLine(
            "$indentation    ${body.definitionAccess}.mediaType -> ${body.definitionAccess}.mediaType to ${body.definitionAccess}.format.encode($bodyExpression)"
        )
    }
    appendLine("$indentation    else -> ktorNotAcceptable($accept, ${ktor.server.id.kotlinString()})")
    appendLine("$indentation}")
}
