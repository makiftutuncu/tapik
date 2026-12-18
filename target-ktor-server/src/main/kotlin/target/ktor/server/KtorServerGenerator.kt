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
            appendRuntimeImports(model.endpoints)
            appendLine()
            appendLine("public interface ${model.serverName} {")
            appendLine("    public val ${model.server.apiProperty}: ${model.server.apiType}")
            model.server.apiDefault?.let { default -> appendLine("        get() = $default") }
            endpoints.forEach { endpoint ->
                appendLine()
                appendHandler(endpoint)
            }
            appendLine("}")
            appendLine()
            appendLine("public fun io.ktor.server.routing.Route.${model.routesName}(handler: ${model.serverName}) {")
            model.endpoints.forEachIndexed { index, endpoint ->
                if (index > 0) appendLine()
                if (endpoint.ktorPath == null) {
                    appendLine("    method(${endpoint.ktorMethod}) {")
                } else {
                    appendLine("    route(${endpoint.ktorPath.kotlinString()}, ${endpoint.ktorMethod}) {")
                }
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

private fun StringBuilder.appendRuntimeImports(endpoints: List<KtorEndpointModel>) {
    val imports = sortedSetOf("dev.akif.tapik.target.ktor.server.handleTapikCall")
    if (endpoints.any { endpoint -> endpoint.ktorPath != null }) imports += "io.ktor.server.routing.route"
    if (endpoints.any { endpoint -> endpoint.ktorPath == null }) imports += "io.ktor.server.routing.method"
    val servers = endpoints.map(KtorEndpointModel::server)
    if (servers.isNotEmpty()) imports += "dev.akif.tapik.target.ktor.server.respondTapik"
    if (servers.any { endpoint -> endpoint.outputs.any { output -> output.bodies.isNotEmpty() } }) {
        imports += "dev.akif.tapik.common.server.selectResponseMediaType"
        imports += "dev.akif.tapik.target.ktor.server.ktorAccept"
        imports += "dev.akif.tapik.target.ktor.server.ktorNotAcceptable"
    }
    if (servers.any { endpoint ->
            endpoint.wireParameters().any { parameter -> parameter.presence !is Fixed<*> } || endpoint.body != null
        }
    ) {
        imports += "dev.akif.tapik.target.ktor.server.decodeRequest"
    }
    if (servers.any { endpoint -> endpoint.wireParameters().any { parameter -> parameter.isRequiredOnWire() } }) {
        imports += "dev.akif.tapik.target.ktor.server.requireKtorInput"
    }
    if (servers.any { endpoint -> endpoint.queries.isNotEmpty() }) {
        imports += "dev.akif.tapik.target.ktor.server.ktorQueryValues"
    }
    if (servers.any { endpoint -> endpoint.paths.any(ServerWireParameter::remaining) }) {
        imports += "dev.akif.tapik.target.ktor.server.joinKtorRemainingPath"
    }
    if (servers.any { endpoint -> endpoint.headers.any { header -> header.presence is Fixed<*> } }) {
        imports += "dev.akif.tapik.target.ktor.server.requireKtorFixedHeader"
    }
    if (servers.any { endpoint -> endpoint.body != null }) {
        imports += "dev.akif.tapik.common.server.matchesRequestMediaType"
        imports += "dev.akif.tapik.target.ktor.server.ktorContentType"
        imports += "dev.akif.tapik.target.ktor.server.ktorUnsupportedMediaType"
        imports += "dev.akif.tapik.target.ktor.server.receiveTapikBody"
    }
    if (servers.any { endpoint -> endpoint.body?.optional == true }) {
        imports += "dev.akif.tapik.target.ktor.server.isTapikBodyEmpty"
    }
    imports.forEach { import -> appendLine("import $import") }
}

private fun ServerEndpointModel.wireParameters(): List<ServerWireParameter> = paths + queries + headers

private fun ServerWireParameter.isRequiredOnWire(): Boolean = !remaining && presence === Required

private fun StringBuilder.appendHandler(endpoint: ServerEndpointModel) {
    endpoint.summary?.let { summary ->
        appendLine("    /** ${summary.replace("*/", "*&#47;").replace("/*", "&#47;*")} */")
    }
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
    appendLine("    $call: io.ktor.server.routing.RoutingCall")
    appendLine(") = handleTapikCall($call) {")
    appendLine(
        "    val ${model.server.apiProperty}: ${model.server.apiType} = ${ktor.handlerLocal}.${model.server.apiProperty}"
    )
    endpoint.paths.zip(ktor.pathKeys).forEach { (parameter, key) ->
        appendRawParameter(endpoint, parameter, "path", call, key)
    }
    endpoint.queries.forEach { parameter -> appendRawParameter(endpoint, parameter, "query", call) }
    endpoint.headers.forEach { parameter -> appendRawParameter(endpoint, parameter, "header", call) }
    endpoint.acceptName?.let { accept ->
        appendLine("    val $accept = ktorAccept($call.request.headers)")
    }
    endpoint.paths.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "path") }
    endpoint.queries.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "query") }
    endpoint.headers.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "header") }
    endpoint.body?.let { body ->
        appendLine(
            "    val ${body.contentTypeName} = ktorContentType($call.request.headers, ${endpoint.id.kotlinString()})"
        )
        appendDecodedBody(endpoint, body, call)
    }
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
    call: String,
    pathKey: String? = null
) {
    val name = parameter.wireName.kotlinString()
    val key = pathKey?.kotlinString()
    val id = endpoint.id.kotlinString()
    if (parameter.presence is Fixed<*>) {
        val expected = "${parameter.definitionAccess}.format.encode(${parameter.definitionAccess}.presence.value)"
        appendLine("    requireKtorFixedHeader($call.request.headers.getAll($name), $expected, $id, $name)")
        return
    }
    val raw =
        when {
            parameter.remaining -> "joinKtorRemainingPath($call.pathParameters.getAll($key), $id, $name)"
            kind == "path" -> "$call.pathParameters[$key]"
            kind == "query" && parameter.repeated -> "$call.request.ktorQueryValues($name)"
            kind == "query" -> "$call.request.ktorQueryValues($name)?.first()"
            parameter.repeated -> "$call.request.headers.getAll($name)"
            else -> "$call.request.headers[$name]"
        }
    val value =
        if (parameter.isRequiredOnWire()) {
            "requireKtorInput($raw, $id, ${kind.kotlinString()}, $name)"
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
        is Fixed<*> -> Unit
    }
}

private fun ServerWireParameter.decodeExpression(
    rawExpression: String,
    location: String
): String = "decodeRequest($definitionAccess.format, $rawExpression, $location)"

private fun StringBuilder.appendDecodedBody(
    endpoint: ServerEndpointModel,
    body: ServerRequestBody,
    call: String
) {
    val location = "${endpoint.id} body".kotlinString()
    appendLine("    val ${body.name} =")
    appendLine("        when {")
    if (body.optional) {
        appendLine("            ${body.contentTypeName} == null && $call.isTapikBodyEmpty() -> null")
    }
    body.alternatives.forEach { alternative ->
        appendLine(
            "            matchesRequestMediaType(${body.contentTypeName}, ${alternative.definitionAccess}.mediaType) ->"
        )
        appendLine(
            "                decodeRequest(${alternative.definitionAccess}.format, $call.receiveTapikBody(), $location)"
        )
    }
    appendLine("            else -> ktorUnsupportedMediaType(${body.contentTypeName}, ${endpoint.id.kotlinString()})")
    appendLine("        }")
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
        val suffix = " does not match ${endpoint.id} output ${output.variantName}".kotlinString()
        appendLine("                \"Status \" + $response.status.code + $suffix")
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
