package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.Default
import dev.akif.tapik.Fixed
import dev.akif.tapik.Method
import dev.akif.tapik.Optional
import dev.akif.tapik.Required
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.kotlinString
import dev.akif.tapik.common.plugin.optimizeKotlinImports
import dev.akif.tapik.common.server.ServerBodyAlternative
import dev.akif.tapik.common.server.ServerOutput
import dev.akif.tapik.common.server.ServerOutputBody
import dev.akif.tapik.common.server.ServerRequestBody
import dev.akif.tapik.common.server.ServerWireParameter

internal class WebFluxGenerator(
    private val packageName: String,
    private val serverName: String,
    private val controllerName: String,
    private val coroutines: Boolean
) {
    fun generate(compiled: CompiledApi): String {
        val model = webFluxApiModel(compiled, packageName, serverName, controllerName)
        return buildString {
            appendLine("package ${model.packageName}")
            appendLine()
            if (model.endpoints.any { endpoint -> endpoint.outputs.any { output -> output.bodies.isNotEmpty() } }) {
                appendLine("import dev.akif.tapik.common.server.selectResponseMediaType")
                appendLine("import dev.akif.tapik.target.spring.webflux.webFluxNotAcceptable")
            }
            if (model.endpoints.any { endpoint ->
                    endpoint.paths.isNotEmpty() ||
                        endpoint.queries.isNotEmpty() ||
                        endpoint.headers.isNotEmpty() ||
                        endpoint.body != null
                }
            ) {
                appendLine("import dev.akif.tapik.target.spring.webflux.decodeRequest")
            }
            if (model.endpoints.any { endpoint -> endpoint.body != null }) {
                appendLine("import dev.akif.tapik.common.server.matchesRequestMediaType")
                appendLine("import dev.akif.tapik.target.spring.webflux.webFluxUnsupportedMediaType")
            }
            if (
                model.endpoints.any { endpoint ->
                    endpoint.queries.any { query -> query.repeated && query.presence === Required } ||
                        endpoint.queries.any { query -> query.presence is Fixed<*> } ||
                        endpoint.headers.any { header -> header.presence is Fixed<*> }
                }
            ) {
                appendLine("import dev.akif.tapik.target.spring.webflux.webFluxBadRequest")
            }
            if (model.endpoints.isNotEmpty()) {
                appendLine("import dev.akif.tapik.target.spring.webflux.webFluxResponse")
            }
            appendLine()
            appendLine("public interface ${model.serverName} {")
            appendLine("    public val ${model.apiProperty}: ${model.apiType}")
            model.apiDefault?.let { default -> appendLine("        get() = $default") }
            model.endpoints.forEach { endpoint ->
                appendLine()
                appendHandler(endpoint, coroutines)
            }
            appendLine("}")
            appendLine()
            appendLine("@org.springframework.web.bind.annotation.RestController")
            appendLine("internal class ${model.controllerName}(")
            appendLine("    private val handler: ${model.serverName}")
            appendLine(") {")
            appendLine("    private val ${model.apiProperty}: ${model.apiType}")
            appendLine("        get() = handler.${model.apiProperty}")
            model.endpoints.forEach { endpoint ->
                appendLine()
                appendMapping(endpoint, coroutines)
            }
            append('}')
        }.optimizeKotlinImports(model.packageName)
    }
}

private fun StringBuilder.appendHandler(
    endpoint: WebFluxEndpointModel,
    coroutines: Boolean
) {
    endpoint.summary?.let { summary ->
        appendLine("    /** ${summary.replace("*/", "*&#47;").replace("/*", "&#47;*")} */")
    }
    val function = if (coroutines) "suspend fun" else "fun"
    val returnType = if (coroutines) endpoint.responseName else "$MONO<${endpoint.responseName}>"
    if (endpoint.handlerParameters.isEmpty()) {
        appendLine("    public $function ${endpoint.handlerName}(): $returnType")
        return
    }
    appendLine("    public $function ${endpoint.handlerName}(")
    endpoint.handlerParameters.forEachIndexed { index, parameter ->
        val default = parameter.defaultExpression?.let { expression -> " = $expression" }.orEmpty()
        val suffix = if (index == endpoint.handlerParameters.lastIndex) "" else ","
        appendLine("        ${parameter.name}: ${parameter.type}$default$suffix")
    }
    appendLine("    ): $returnType")
}

private fun StringBuilder.appendMapping(
    endpoint: WebFluxEndpointModel,
    coroutines: Boolean
) {
    appendLine("    ${endpoint.mappingAnnotation()}")
    val parameters = endpoint.mappingParameters()
    val function = if (coroutines) "suspend fun" else "fun"
    val returnType = if (coroutines) RESPONSE_ENTITY else "$MONO<$RESPONSE_ENTITY>"
    if (parameters.isEmpty()) {
        appendLine("    public $function ${endpoint.mappingName}(): $returnType {")
    } else {
        appendLine("    public $function ${endpoint.mappingName}(")
        parameters.forEachIndexed { index, parameter ->
            val suffix = if (index == parameters.lastIndex) "" else ","
            appendLine("        ${parameter.declaration}$suffix")
        }
        appendLine("    ): $returnType {")
    }
    endpoint.paths.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "path") }
    endpoint.repeatedQueriesParameter?.let { queryParameters ->
        endpoint.queries.filter(ServerWireParameter::repeated).forEach { parameter ->
            val access = "$queryParameters[${parameter.wireName.kotlinString()}]"
            val value =
                if (parameter.presence === Required) {
                    "$access ?: webFluxBadRequest(${"${endpoint.id} query ${parameter.wireName} is required".kotlinString()})"
                } else {
                    access
                }
            appendLine("        val ${parameter.rawName} = $value")
        }
    }
    endpoint.queries.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "query") }
    endpoint.headers.forEach { parameter -> appendDecodedParameter(endpoint, parameter, "header") }
    endpoint.body?.let { body -> appendDecodedBody(endpoint, body) }
    val call =
        buildString {
            if (endpoint.handlerParameters.isEmpty()) {
                appendLine("this.handler.${endpoint.handlerName}()")
            } else {
                appendLine("this.handler.${endpoint.handlerName}(")
                endpoint.handlerParameters.forEachIndexed { index, parameter ->
                    val suffix = if (index == endpoint.handlerParameters.lastIndex) "" else ","
                    appendLine("    ${parameter.name} = ${parameter.name}$suffix")
                }
                appendLine(")")
            }
        }.trimEnd()
    val encoding =
        buildString {
            appendLine("        when (response) {")
            endpoint.outputs.forEach { output -> appendEncodedOutput(endpoint, output) }
            appendLine("        }")
        }.trimEnd()
    if (coroutines) {
        appendLine("        return ${call.indented("        ").trimStart()}.let { response ->")
        appendLine(encoding.indented("    "))
        appendLine("        }")
    } else {
        appendLine("        return ${call.indented("        ").trimStart()}.map { response ->")
        appendLine(encoding.indented("    "))
        appendLine("        }")
    }
    appendLine("    }")
}

private fun String.indented(indentation: String): String =
    lines().joinToString("\n") { line -> if (line.isEmpty()) line else indentation + line }

private const val MONO: String = "reactor.core.publisher.Mono"
private const val RESPONSE_ENTITY: String = "org.springframework.http.ResponseEntity<kotlin.ByteArray>"

private data class MappingParameter(
    val declaration: String,
    val required: Boolean
)

private fun WebFluxEndpointModel.mappingParameters(): List<MappingParameter> =
    buildList {
        paths.forEach { parameter ->
            add(
                MappingParameter(
                    "@org.springframework.web.bind.annotation.PathVariable(name = ${parameter.wireName.kotlinString()}) ${parameter.rawName}: kotlin.String",
                    required = true
                )
            )
        }
        queries.filterNot(ServerWireParameter::repeated).forEach { parameter ->
            val required = parameter.presence === Required
            add(
                MappingParameter(
                    "@org.springframework.web.bind.annotation.RequestParam(name = ${parameter.wireName.kotlinString()}, required = $required) ${parameter.rawName}: kotlin.String${if (required) "" else "? = null"}",
                    required
                )
            )
        }
        repeatedQueriesParameter?.let { name ->
            add(
                MappingParameter(
                    "@org.springframework.web.bind.annotation.RequestParam $name: org.springframework.util.MultiValueMap<kotlin.String, kotlin.String>",
                    required = false
                )
            )
        }
        headers.forEach { parameter ->
            val required = parameter.presence === Required || parameter.presence is Fixed<*>
            add(
                MappingParameter(
                    "@org.springframework.web.bind.annotation.RequestHeader(name = ${parameter.wireName.kotlinString()}, required = $required) ${parameter.rawName}: kotlin.String${if (required) "" else "? = null"}",
                    required
                )
            )
        }
        body?.let { body ->
            add(
                MappingParameter(
                    "@org.springframework.web.bind.annotation.RequestBody(required = ${!body.optional}) ${body.rawName}: kotlin.ByteArray${if (body.optional) "? = null" else ""}",
                    required = !body.optional
                )
            )
            add(
                MappingParameter(
                    "@org.springframework.web.bind.annotation.RequestHeader(name = org.springframework.http.HttpHeaders.CONTENT_TYPE, required = ${!body.optional}) ${body.contentTypeName}: kotlin.String${if (body.optional) "? = null" else ""}",
                    required = !body.optional
                )
            )
        }
        acceptParameter?.let { name ->
            add(
                MappingParameter(
                    "@org.springframework.web.bind.annotation.RequestHeader(name = org.springframework.http.HttpHeaders.ACCEPT, required = false) $name: kotlin.String? = null",
                    required = false
                )
            )
        }
    }.sortedByDescending(MappingParameter::required)

private fun WebFluxEndpointModel.mappingAnnotation(): String {
    val attributes = mutableListOf("path = [${pathTemplate.kotlinString()}]")
    val consumes =
        body
            ?.alternatives
            ?.map(ServerBodyAlternative::mediaType)
            .orEmpty()
            .distinct()
    if (consumes.isNotEmpty() && body?.optional == false) {
        attributes += "consumes = ${consumes.stringArray()}"
    }
    val produces = outputs.flatMap { output -> output.bodies.map(ServerOutputBody::mediaType) }.distinct()
    val allowsBodylessResponse = outputs.any { output -> output.bodies.isEmpty() || output.allowsNoBody }
    if (produces.isNotEmpty() && !allowsBodylessResponse) attributes += "produces = ${produces.stringArray()}"
    val annotation =
        when (method) {
            Method.GET -> "GetMapping"
            Method.POST -> "PostMapping"
            Method.PUT -> "PutMapping"
            Method.PATCH -> "PatchMapping"
            Method.DELETE -> "DeleteMapping"
            Method.HEAD, Method.OPTIONS, Method.TRACE -> "RequestMapping"
            Method.CONNECT, Method.QUERY -> error("Unsupported Spring WebFlux method $method")
        }
    if (annotation == "RequestMapping") {
        attributes.add(0, "method = [org.springframework.web.bind.annotation.RequestMethod.$method]")
    }
    return "@org.springframework.web.bind.annotation.$annotation(${attributes.joinToString()})"
}

private fun List<String>.stringArray(): String = joinToString(prefix = "[", postfix = "]") { it.kotlinString() }

private fun StringBuilder.appendDecodedParameter(
    endpoint: WebFluxEndpointModel,
    parameter: ServerWireParameter,
    kind: String
) {
    val location = "${endpoint.id} $kind ${parameter.wireName}".kotlinString()
    val decodedParameter = parameter.decodeExpression(parameter.rawName, location)
    val decodedRaw = parameter.decodeExpression("raw", location)
    when (val presence = parameter.presence) {
        Required -> appendLine("        val ${parameter.name} = $decodedParameter")
        Optional ->
            appendLine(
                "        val ${parameter.name} = ${parameter.rawName}?.let { raw -> $decodedRaw }"
            )
        is Default<*> ->
            appendLine(
                "        val ${parameter.name} = ${parameter.rawName}?.let { raw -> $decodedRaw } ?: ${parameter.definitionAccess}.presence.value"
            )
        is Fixed<*> -> {
            appendLine("        val ${parameter.name} = $decodedParameter")
            appendLine("        if (${parameter.name} != ${parameter.definitionAccess}.presence.value) {")
            appendLine(
                "            webFluxBadRequest(${"${endpoint.id} $kind ${parameter.wireName} does not match its fixed value".kotlinString()})"
            )
            appendLine("        }")
        }
    }
}

private fun ServerWireParameter.decodeExpression(
    rawExpression: String,
    location: String
): String = "decodeRequest($definitionAccess.format, $rawExpression, $location)"

private fun StringBuilder.appendDecodedBody(
    endpoint: WebFluxEndpointModel,
    body: ServerRequestBody
) {
    val location = "${endpoint.id} body".kotlinString()
    if (body.optional) {
        appendLine("        val ${body.name} =")
        appendLine("            if (${body.rawName} == null) {")
        appendLine("                null")
        appendLine("            } else {")
        appendBodySelection(endpoint, body, location, indentation = "                ")
        appendLine("            }")
    } else {
        appendLine("        val ${body.name} =")
        appendBodySelection(endpoint, body, location, indentation = "            ")
    }
}

private fun StringBuilder.appendBodySelection(
    endpoint: WebFluxEndpointModel,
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
        "$indentation    else -> webFluxUnsupportedMediaType(${body.contentTypeName}, ${endpoint.id.kotlinString()})"
    )
    appendLine("$indentation}")
}

private fun StringBuilder.appendEncodedOutput(
    endpoint: WebFluxEndpointModel,
    output: ServerOutput
) {
    appendLine("            is ${endpoint.responseName}.${output.variantName} -> {")
    if (output.statusCode == null) {
        appendLine("                require(${output.definitionAccess}.matcher.matches(response.status)) {")
        appendLine(
            "                    \"Status \${response.status.code} does not match ${endpoint.id} output ${output.variantName}\""
        )
        appendLine("                }")
    }
    if (output.headers.isEmpty()) {
        appendLine(
            "                val headers = kotlin.collections.emptyMap<kotlin.String, kotlin.collections.List<kotlin.String>>()"
        )
    } else {
        appendLine("                val headers = buildMap {")
        output.headers.forEach { header ->
            val value =
                when (header.presence) {
                    is Fixed<*> -> "${header.definitionAccess}.presence.value"
                    is Default<*> ->
                        "response.${requireNotNull(header.name)} ?: ${header.definitionAccess}.presence.value"
                    Required, Optional -> "response.${requireNotNull(header.name)}"
                }
            if (header.presence === Optional) {
                appendLine(
                    "                    $value?.let { header -> put(${header.wireName.kotlinString()}, listOf(${header.definitionAccess}.format.encode(header))) }"
                )
            } else {
                appendLine(
                    "                    put(${header.wireName.kotlinString()}, listOf(${header.definitionAccess}.format.encode($value)))"
                )
            }
        }
        appendLine("                }")
    }
    appendEncodedBody(endpoint, output)
    val statusCode = output.statusCode?.toString() ?: "response.status.code"
    appendLine("                webFluxResponse($statusCode, headers, encodedBody)")
    appendLine("            }")
}

private fun StringBuilder.appendEncodedBody(
    endpoint: WebFluxEndpointModel,
    output: ServerOutput
) {
    when {
        output.bodies.isEmpty() ->
            appendLine(
                "                val encodedBody: kotlin.Pair<dev.akif.tapik.MediaType, kotlin.ByteArray>? = null"
            )
        output.allowsNoBody -> {
            appendLine("                val encodedBody =")
            appendLine("                    response.body?.let { body ->")
            appendBodyEncoding(endpoint, output, "body", "                        ")
            appendLine("                    }")
        }
        else -> {
            appendLine("                val encodedBody =")
            appendBodyEncoding(endpoint, output, "response.body", "                    ")
        }
    }
}

private fun StringBuilder.appendBodyEncoding(
    endpoint: WebFluxEndpointModel,
    output: ServerOutput,
    bodyExpression: String,
    indentation: String
) {
    val accept = requireNotNull(endpoint.acceptParameter)
    val offered = output.bodies.joinToString { body -> "${body.definitionAccess}.mediaType" }
    appendLine(
        "${indentation}when (selectResponseMediaType($accept, kotlin.collections.listOf($offered))) {"
    )
    output.bodies.forEach { body ->
        appendLine(
            "$indentation    ${body.definitionAccess}.mediaType -> ${body.definitionAccess}.mediaType to ${body.definitionAccess}.format.encode($bodyExpression)"
        )
    }
    appendLine("$indentation    else -> webFluxNotAcceptable($accept, ${endpoint.id.kotlinString()})")
    appendLine("$indentation}")
}
