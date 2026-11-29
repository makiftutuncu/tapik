package dev.akif.tapik.target.spring.webmvc

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.CompiledEndpoint
import dev.akif.tapik.common.plugin.EndpointTypeNames
import dev.akif.tapik.common.plugin.KotlinClassClassifier
import dev.akif.tapik.common.plugin.KotlinType
import dev.akif.tapik.common.plugin.argument
import dev.akif.tapik.common.plugin.endpointTypeNames
import dev.akif.tapik.common.plugin.kotlinIdentifier
import dev.akif.tapik.common.plugin.kotlinNameSource
import dev.akif.tapik.common.plugin.kotlinPropertyAccess
import dev.akif.tapik.common.plugin.lowerCamel
import dev.akif.tapik.common.plugin.pathTemplate
import dev.akif.tapik.common.plugin.toKotlinSourceType
import dev.akif.tapik.common.plugin.tupleElements
import dev.akif.tapik.common.plugin.uniqueKotlinName

internal fun webMvcApiModel(
    compiled: CompiledApi,
    packageName: String,
    serverName: String,
    controllerName: String
): WebMvcApiModel {
    val api = compiled.value
    val apiSimpleName = api.javaClass.simpleName
    val apiType =
        requireNotNull(api.javaClass.canonicalName) {
            "Spring WebMVC generation requires a canonical API type for '${api.apiId}'"
        }
    val apiProperty = apiSimpleName.lowerCamel("api") + "Api"
    val handlerNames = mutableSetOf<String>()
    val mappingNames = mutableSetOf<String>()
    val endpointTypes = endpointTypeNames(compiled)
    return WebMvcApiModel(
        packageName = packageName,
        serverName = serverName,
        controllerName = controllerName,
        apiType = apiType,
        apiProperty = apiProperty,
        endpoints =
            compiled.endpoints.zip(endpointTypes).map { (endpoint, typeNames) ->
                val propertyName = endpoint.kotlinNameSource()
                val handlerName = uniqueKotlinName(propertyName.kotlinIdentifier("endpoint"), handlerNames)
                endpoint.toModel(
                    apiProperty = apiProperty,
                    handlerName = handlerName,
                    mappingName = uniqueKotlinName(handlerName.removeSurrounding("`"), mappingNames),
                    typeNames = typeNames
                )
            }
    )
}

private fun CompiledEndpoint.toModel(
    apiProperty: String,
    handlerName: String,
    mappingName: String,
    typeNames: EndpointTypeNames
): WebMvcEndpointModel {
    require(value.method != Method.CONNECT && value.method != Method.QUERY) {
        "${value.id} uses ${value.method}, which Spring WebMVC cannot map"
    }
    val endpointAccess = kotlinPropertyAccess(apiProperty)
    val usedNames = mutableSetOf<String>()
    val usedRawNames = mutableSetOf<String>()

    val pathTypes = type.argument(0, value.id).tupleElements("${value.id} paths")
    require(pathTypes.size == value.uri.paths.values.size) {
        "${value.id} compiled path types do not match its runtime path variables"
    }
    val paths =
        value.uri.paths.values.mapIndexed { index, path ->
            val compiledPathType = pathTypes[index]
            val remaining = path is RemainingPath
            val valueType =
                if (remaining) {
                    require(
                        (compiledPathType.classifier as? KotlinClassClassifier)?.name == "dev.akif.tapik.RemainingPath"
                    ) {
                        "${value.id} remaining path '${path.name}' does not match its compiled type"
                    }
                    "kotlin.collections.List<kotlin.String>"
                } else {
                    compiledPathType
                        .argument(0, "${value.id} path '${path.name}'")
                        .toKotlinSourceType("${value.id} path '${path.name}'")
                        .source
                }
            val name = uniqueKotlinName(path.name.kotlinIdentifier("path${index + 1}"), usedNames)
            val rawName = uniqueKotlinName(name.removeSurrounding("`") + "Raw", usedRawNames)
            WebMvcWireParameter(
                name = name,
                rawName = rawName,
                wireName = path.name,
                type = valueType,
                definitionAccess = "$endpointAccess.uri.paths._${index + 1}",
                presence = Required
            ) to WebMvcParameter(name, valueType)
        }

    val queryTypes = type.argument(1, value.id).tupleElements("${value.id} queries")
    require(queryTypes.size == value.uri.queries.values.size) {
        "${value.id} compiled query types do not match its runtime query parameters"
    }
    val queries =
        value.uri.queries.values.mapIndexed { index, query ->
            val queryType = queryTypes[index]
            val elementType =
                queryType
                    .argument(0, "${value.id} query '${query.name}'")
                    .toKotlinSourceType("${value.id} query '${query.name}'")
                    .source
            val repeated = query is RepeatedQueryParameter<*, *>
            val typeName = if (repeated) "kotlin.collections.List<$elementType>" else elementType
            val presence =
                when (query) {
                    is QueryParameter<*, *> -> query.presence
                    is RepeatedQueryParameter<*, *> -> query.presence
                }
            val name = uniqueKotlinName(query.name.kotlinIdentifier("query${index + 1}"), usedNames)
            val rawName = uniqueKotlinName(name.removeSurrounding("`") + "Raw", usedRawNames)
            val access = "$endpointAccess.uri.queries._${index + 1}"
            val parameter =
                when (presence) {
                    Required -> WebMvcParameter(name, typeName)
                    Optional -> WebMvcParameter(name, "$typeName?", "null")
                    is Default<*> -> WebMvcParameter(name, typeName, "$access.presence.value")
                    is Fixed<*> -> error("Query parameters cannot be fixed")
                }
            WebMvcWireParameter(
                name = name,
                rawName = rawName,
                wireName = query.name,
                type = typeName,
                definitionAccess = access,
                presence = presence,
                repeated = repeated
            ) to parameter
        }

    val headerTypes = type.argument(2, value.id).tupleElements("${value.id} headers")
    require(headerTypes.size == value.headers.values.size) {
        "${value.id} compiled header types do not match its runtime headers"
    }
    val headers =
        value.headers.values.mapIndexed { index, header ->
            val valueType =
                headerTypes[index]
                    .argument(0, "${value.id} header '${header.name}'")
                    .toKotlinSourceType("${value.id} header '${header.name}'")
                    .source
            val access = "$endpointAccess.headers._${index + 1}"
            val name = uniqueKotlinName(header.name.kotlinIdentifier("header${index + 1}"), usedNames)
            val rawName = uniqueKotlinName(name.removeSurrounding("`") + "Raw", usedRawNames)
            val parameter =
                when (header.presence) {
                    Required -> WebMvcParameter(name, valueType)
                    Optional -> WebMvcParameter(name, "$valueType?", "null")
                    is Default<*> -> WebMvcParameter(name, valueType, "$access.presence.value")
                    is Fixed<*> -> null
                }
            WebMvcWireParameter(
                name = name,
                rawName = rawName,
                wireName = header.name,
                type = valueType,
                definitionAccess = access,
                presence = header.presence
            ) to parameter
        }

    val body = requestBody(type.argument(3, value.id), value.input, endpointAccess, value.id, usedNames, usedRawNames)
    val requiredParameters =
        buildList {
            addAll(paths.map { it.second })
            addAll(queries.map { it.second }.filter { it.defaultExpression == null })
            addAll(headers.mapNotNull { it.second }.filter { it.defaultExpression == null })
            body?.takeIf { !it.optional }?.let { add(WebMvcParameter(it.name, it.type)) }
        }
    val optionalParameters =
        buildList {
            addAll(queries.map { it.second }.filter { it.defaultExpression != null })
            addAll(headers.mapNotNull { it.second }.filter { it.defaultExpression != null })
            body?.takeIf(WebMvcRequestBody::optional)?.let {
                add(WebMvcParameter(it.name, "${it.type}?", "null"))
            }
        }
    val outputs =
        outputs(type.argument(4, value.id), value.outputs, endpointAccess, value.id, typeNames.responseVariants)
    val repeatedQueriesParameter =
        if (queries.any { (query, _) -> query.repeated }) uniqueKotlinName("queryParameters", usedRawNames) else null
    val acceptParameter =
        if (outputs.any { it.bodies.isNotEmpty() }) uniqueKotlinName("accept", usedRawNames) else null

    return WebMvcEndpointModel(
        id = value.id,
        endpointAccess = endpointAccess,
        handlerName = handlerName,
        mappingName = mappingName,
        summary = value.documentation.summary,
        method = value.method,
        responseName = typeNames.response,
        pathTemplate = value.uri.pathTemplate(),
        paths = paths.map { it.first },
        queries = queries.map { it.first },
        headers = headers.map { it.first },
        body = body,
        handlerParameters = requiredParameters + optionalParameters,
        outputs = outputs,
        repeatedQueriesParameter = repeatedQueriesParameter,
        acceptParameter = acceptParameter
    )
}

private fun requestBody(
    inputType: KotlinType,
    input: Input,
    endpointAccess: String,
    endpointId: String,
    usedNames: MutableSet<String>,
    usedRawNames: MutableSet<String>
): WebMvcRequestBody? {
    if (input is NoInput) return null
    require(input is BodyInput<*>) { "$endpointId has unsupported input '${input::class.simpleName}'" }
    val bodyTypes = inputType.argument(0, "$endpointId input").tupleElements("$endpointId input bodies")
    require(bodyTypes.size == input.bodies.values.size) {
        "$endpointId compiled input body types do not match its runtime bodies"
    }
    val encoded =
        input.bodies.values
            .withIndex()
            .filter { (_, body) -> body is Body<*> }
    if (encoded.isEmpty()) return null
    val types =
        encoded.map { (index, _) ->
            bodyTypes[index]
                .argument(0, "$endpointId request body")
                .toKotlinSourceType("$endpointId request body")
                .source
        }
    require(types.distinct().size == 1) { "$endpointId request body alternatives must decode to one value type" }
    val name = uniqueKotlinName("body", usedNames)
    return WebMvcRequestBody(
        name = name,
        rawName = uniqueKotlinName("bodyBytes", usedRawNames),
        contentTypeName = uniqueKotlinName("contentType", usedRawNames),
        type = types.first(),
        alternatives =
            encoded.map { (index, alternative) ->
                WebMvcBodyAlternative(
                    definitionAccess = "$endpointAccess.input.bodies._${index + 1}",
                    mediaType = (alternative as Body<*>).mediaType.value
                )
            },
        optional = input.bodies.values.any { body -> body is NoBody }
    )
}

private fun outputs(
    outputsType: KotlinType,
    outputs: Outputs,
    endpointAccess: String,
    endpointId: String,
    variantNames: List<String>
): List<WebMvcOutput> {
    val compiledTypes =
        if ((outputsType.classifier as? KotlinClassClassifier)?.name == "dev.akif.tapik.DefaultOutput") {
            emptyList()
        } else {
            outputsType.tupleElements("$endpointId outputs")
        }
    require(compiledTypes.isEmpty() || compiledTypes.size == outputs.values.size) {
        "$endpointId compiled output types do not match its runtime outputs"
    }
    return outputs.values.mapIndexed { index, alternative ->
        val output =
            alternative as? Output<*, *, *>
                ?: throw IllegalArgumentException(
                    "$endpointId has unsupported output '${alternative::class.simpleName}'"
                )
        val outputAccess =
            if (compiledTypes.isEmpty()) {
                "($endpointAccess.outputs.values[$index] as dev.akif.tapik.Output<*, *, *>)"
            } else {
                "$endpointAccess.outputs._${index + 1}"
            }
        val outputType = compiledTypes.getOrNull(index)
        val bodyTypes =
            outputType
                ?.argument(
                    1,
                    "$endpointId output ${index + 1}"
                )?.tupleElements("$endpointId output bodies")
        val headerTypes =
            outputType
                ?.argument(
                    2,
                    "$endpointId output ${index + 1}"
                )?.tupleElements("$endpointId output headers")
        val bodies =
            output.bodies.values.mapIndexedNotNull { bodyIndex, body ->
                if (body !is Body<*>) return@mapIndexedNotNull null
                val bodyType =
                    requireNotNull(bodyTypes?.getOrNull(bodyIndex)) {
                        "$endpointId output ${index + 1} is missing its compiled body type"
                    }
                WebMvcOutputBody(
                    type =
                        bodyType
                            .argument(0, "$endpointId output body")
                            .toKotlinSourceType("$endpointId output body"),
                    definitionAccess = "$outputAccess.bodies._${bodyIndex + 1}",
                    mediaType = body.mediaType.value
                )
            }
        require(bodies.map { body -> body.type.source }.distinct().size <= 1) {
            "$endpointId output ${index + 1} body alternatives must encode one value type"
        }
        validateResponseHeaders(
            endpointId = endpointId,
            outputNumber = index + 1,
            hasBody = bodies.isNotEmpty(),
            headers = output.headers
        )
        val exact = output.matcher as? ExactStatus
        val usedHeaderNames =
            mutableSetOf<String>().apply {
                if (exact == null) add("status")
                if (bodies.isNotEmpty()) add("body")
            }
        val headers =
            output.headers.values.mapIndexed { headerIndex, header ->
                val headerType =
                    requireNotNull(headerTypes?.getOrNull(headerIndex)) {
                        "$endpointId output ${index + 1} is missing its compiled header type"
                    }
                val rawType =
                    headerType
                        .argument(0, "$endpointId output header '${header.name}'")
                        .toKotlinSourceType("$endpointId output header '${header.name}'")
                val renderedType =
                    when (header.presence) {
                        Optional, is Default<*> -> rawType.asNullable()
                        Required, is Fixed<*> -> rawType
                    }
                WebMvcOutputHeader(
                    name =
                        if (header.presence is Fixed<*>) {
                            null
                        } else {
                            uniqueKotlinName(header.name.lowerCamel("header${headerIndex + 1}"), usedHeaderNames)
                        },
                    wireName = header.name,
                    type = renderedType,
                    definitionAccess = "$outputAccess.headers._${headerIndex + 1}",
                    presence = header.presence,
                    defaultExpression =
                        when (header.presence) {
                            Optional, is Default<*> -> "null"
                            Required, is Fixed<*> -> null
                        }
                )
            }
        WebMvcOutput(
            variantName = variantNames[index],
            statusCode = exact?.status?.code,
            definitionAccess = outputAccess,
            bodies = bodies,
            allowsNoBody = output.bodies.values.any { body -> body is NoBody },
            headers = headers
        )
    }
}
