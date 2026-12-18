package dev.akif.tapik.common.client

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
import dev.akif.tapik.common.plugin.kotlinObjectReference
import dev.akif.tapik.common.plugin.kotlinPropertyAccess
import dev.akif.tapik.common.plugin.lowerCamel
import dev.akif.tapik.common.plugin.toKotlinSourceType
import dev.akif.tapik.common.plugin.tupleElements
import dev.akif.tapik.common.plugin.uniqueKotlinName

/**
 * Builds the framework-free client generation model of a compiled API.
 *
 * Method names and method parameter names are allocated deterministically in declaration order. Checks shared by
 * every client target fail with an [IllegalArgumentException] naming the endpoint, or [targetName] when the API itself
 * cannot be generated.
 *
 * @param compiled compiled API to interpret.
 * @param targetName client target display name used in diagnostics, such as `Ktor client`.
 * @return the client generation model.
 */
fun clientApiModel(
    compiled: CompiledApi,
    targetName: String
): ClientApiModel {
    val api = compiled.value
    val apiType =
        requireNotNull(api.javaClass.canonicalName) {
            "$targetName generation requires a canonical API type for '${api.apiId}'"
        }
    val apiSimpleName = api.javaClass.simpleName
    val apiProperty = apiSimpleName.lowerCamel("api").removeSurrounding("`") + "Api"
    val methodNames = mutableSetOf<String>()
    return ClientApiModel(
        apiType = apiType,
        apiProperty = apiProperty,
        apiDefault = api.kotlinObjectReference(),
        endpoints =
            compiled.endpoints.zip(endpointTypeNames(compiled)).map { (endpoint, typeNames) ->
                endpoint.toModel(
                    apiProperty = apiProperty,
                    methodName =
                        uniqueKotlinName(
                            endpoint.kotlinNameSource().kotlinIdentifier("endpoint"),
                            methodNames
                        ),
                    typeNames = typeNames
                )
            }
    )
}

/**
 * Requires a generated client interface to keep clear of the shared endpoint types.
 *
 * @param compiled compiled API whose shared endpoint types are generated alongside the client.
 * @param clientSuffix configured `clientSuffix` that produced [clientName].
 * @param clientName simple name of the client interface.
 * @param clientPath relative source path of the client interface.
 * @param endpointTypesPath relative source path of the shared endpoint types.
 * @param targetName client target display name used in diagnostics, such as `Ktor client`.
 * @throws IllegalArgumentException naming `clientSuffix` when the client interface would share the endpoint types'
 * source path, compared case-insensitively, or the name of a shared response or request-body type.
 */
fun requireDistinctClientName(
    compiled: CompiledApi,
    clientSuffix: String,
    clientName: String,
    clientPath: String,
    endpointTypesPath: String,
    targetName: String
) {
    require(!clientPath.equals(endpointTypesPath, ignoreCase = true)) {
        "$targetName target 'clientSuffix' $clientSuffix gives $clientName the source path of the shared endpoint types"
    }
    val sharedTypeNames = endpointTypeNames(compiled).flatMap { names -> listOf(names.response, names.requestBody) }
    require(clientName !in sharedTypeNames) {
        "$targetName target 'clientSuffix' $clientSuffix gives $clientName the name of a shared endpoint type"
    }
}

private fun CompiledEndpoint.toModel(
    apiProperty: String,
    methodName: String,
    typeNames: EndpointTypeNames
): ClientEndpointModel {
    val endpointAccess = kotlinPropertyAccess(apiProperty)
    val usedNames = mutableSetOf(apiProperty)

    val pathTypes = type.argument(0, value.id).tupleElements("${value.id} paths")
    require(pathTypes.size == value.uri.paths.values.size) {
        "${value.id} compiled path types do not match its runtime path variables"
    }
    val paths =
        value.uri.paths.values.mapIndexed { index, path ->
            val compiledPathType = pathTypes[index]
            val remaining = path is RemainingPath
            val pathType =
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
            ClientWireParameter(
                name = name,
                wireName = path.name,
                type = pathType,
                definitionAccess = "$endpointAccess.uri.paths._${index + 1}",
                presence = Required,
                remaining = remaining
            ) to ClientParameter(name, pathType)
        }

    val queryTypes = type.argument(1, value.id).tupleElements("${value.id} queries")
    require(queryTypes.size == value.uri.queries.values.size) {
        "${value.id} compiled query types do not match its runtime query parameters"
    }
    val queries =
        value.uri.queries.values.mapIndexed { index, query ->
            val elementType =
                queryTypes[index]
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
            val access = "$endpointAccess.uri.queries._${index + 1}"
            val parameter =
                when (presence) {
                    Required -> ClientParameter(name, typeName)
                    Optional -> ClientParameter(name, "$typeName?", "null")
                    is Default<*> -> ClientParameter(name, typeName, "$access.presence.value")
                    is Fixed<*> -> error("Query parameters cannot be fixed")
                }
            ClientWireParameter(
                name = name,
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
            val parameter =
                if (header.presence is Fixed<*>) {
                    null
                } else {
                    val name = uniqueKotlinName(header.name.kotlinIdentifier("header${index + 1}"), usedNames)
                    when (header.presence) {
                        Optional -> ClientParameter(name, "$valueType?", "null")
                        is Default<*> -> ClientParameter(name, valueType, "$access.presence.value")
                        else -> ClientParameter(name, valueType)
                    }
                }
            ClientWireParameter(
                name = parameter?.name,
                wireName = header.name,
                type = valueType,
                definitionAccess = access,
                presence = header.presence
            ) to parameter
        }

    val body =
        requestBody(
            inputType = type.argument(3, value.id),
            input = value.input,
            endpointAccess = endpointAccess,
            endpointId = value.id,
            parameterNames = usedNames,
            choiceTypeName = typeNames.requestBody,
            variantNames = typeNames.requestBodyVariants
        )
    val queryParameters = queries.map { (_, parameter) -> parameter }
    val headerParameters = headers.mapNotNull { (_, parameter) -> parameter }
    val requiredParameters =
        buildList {
            addAll(paths.map { (_, parameter) -> parameter })
            addAll(queryParameters.filter { it.defaultExpression == null })
            addAll(headerParameters.filter { it.defaultExpression == null })
            body?.takeIf { !it.optional }?.let { add(ClientParameter(it.name, it.parameterType)) }
        }
    val optionalParameters =
        buildList {
            addAll(queryParameters.filter { it.defaultExpression != null })
            addAll(headerParameters.filter { it.defaultExpression != null })
            body?.takeIf(ClientRequestBody::optional)?.let {
                add(ClientParameter(it.name, "${it.parameterType}?", "null"))
            }
        }

    fun model(outputRoot: String): ClientEndpointModel =
        ClientEndpointModel(
            id = value.id,
            endpointAccess = endpointAccess,
            methodName = methodName,
            summary = value.documentation.summary,
            responseName = typeNames.response,
            paths = paths.map { (path, _) -> path },
            queries = queries.map { (query, _) -> query },
            headers = headers.map { (header, _) -> header },
            body = body,
            parameters = requiredParameters + optionalParameters,
            outputs =
                outputs(
                    type.argument(4, value.id),
                    value.outputs,
                    outputRoot,
                    value.id,
                    typeNames.responseVariants
                )
        )

    // Response decoding declares a local per response header field, and a field may share the API property's name.
    // Output definitions are therefore reached through the method's endpoint local, whose name is allocated clear of
    // every response field. Root names do not affect any allocated name, so the endpoint local is the same in both.
    return model(endpointAccess).let { provisional -> model(provisional.localNames.endpoint) }
}

private fun requestBody(
    inputType: KotlinType,
    input: Input,
    endpointAccess: String,
    endpointId: String,
    parameterNames: MutableSet<String>,
    choiceTypeName: String?,
    variantNames: List<String>
): ClientRequestBody? {
    if (input is NoInput) return null
    require(input is BodyInput<*>) { "$endpointId has unsupported input '${input::class.simpleName}'" }
    val bodyTypes = inputType.argument(0, "$endpointId input").tupleElements("$endpointId input bodies")
    require(bodyTypes.size == input.bodies.values.size) {
        "$endpointId compiled input body types do not match its runtime bodies"
    }
    val encoded =
        input.bodies.values
            .withIndex()
            .filter { (_, alternative) -> alternative is Body<*> }
    if (encoded.isEmpty()) return null
    val valueTypes =
        encoded.map { (index, _) ->
            bodyTypes[index]
                .argument(0, "$endpointId request body")
                .toKotlinSourceType("$endpointId request body")
        }
    require(valueTypes.distinct().size == 1) {
        "$endpointId request body representations must encode one value type"
    }
    return ClientRequestBody(
        name = uniqueKotlinName("body", parameterNames),
        valueType = valueTypes.first(),
        choiceTypeName = choiceTypeName,
        alternatives =
            encoded.mapIndexed { variantIndex, (index, _) ->
                ClientBodyAlternative(
                    variantName = variantNames[variantIndex],
                    definitionAccess = "$endpointAccess.input.bodies._${index + 1}"
                )
            },
        optional = input.bodies.values.any { alternative -> alternative is NoBody }
    )
}

private fun outputs(
    outputsType: KotlinType,
    outputs: Outputs,
    endpointAccess: String,
    endpointId: String,
    variantNames: List<String>
): List<ClientOutput> {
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
                ?.argument(1, "$endpointId output ${index + 1}")
                ?.tupleElements("$endpointId output bodies")
        val headerTypes =
            outputType
                ?.argument(2, "$endpointId output ${index + 1}")
                ?.tupleElements("$endpointId output headers")
        val bodies =
            output.bodies.values.mapIndexedNotNull { bodyIndex, body ->
                if (body !is Body<*>) return@mapIndexedNotNull null
                val bodyType =
                    requireNotNull(bodyTypes?.getOrNull(bodyIndex)) {
                        "$endpointId output ${index + 1} is missing its compiled body type"
                    }
                ClientOutputBody(
                    type =
                        bodyType
                            .argument(0, "$endpointId output body")
                            .toKotlinSourceType("$endpointId output body"),
                    definitionAccess = "$outputAccess.bodies._${bodyIndex + 1}"
                )
            }
        val carriesStatus = output.matcher !is ExactStatus
        val usedHeaderNames =
            mutableSetOf<String>().apply {
                if (carriesStatus) add("status")
                if (bodies.isNotEmpty()) add("body")
            }
        val headers = mutableListOf<ClientOutputHeader>()
        val fixedHeaders = mutableListOf<ClientFixedOutputHeader>()
        output.headers.values.forEachIndexed { headerIndex, header ->
            val headerType =
                requireNotNull(headerTypes?.getOrNull(headerIndex)) {
                    "$endpointId output ${index + 1} is missing its compiled header type"
                }
            val definitionAccess = "$outputAccess.headers._${headerIndex + 1}"
            if (header.presence is Fixed<*>) {
                fixedHeaders += ClientFixedOutputHeader(header.name, definitionAccess)
            } else {
                val rawType =
                    headerType
                        .argument(0, "$endpointId output header '${header.name}'")
                        .toKotlinSourceType("$endpointId output header '${header.name}'")
                val renderedType =
                    if (header.presence === Optional || header.presence is Default<*>) rawType.asNullable() else rawType
                headers +=
                    ClientOutputHeader(
                        name = uniqueKotlinName(header.name.lowerCamel("header${headerIndex + 1}"), usedHeaderNames),
                        wireName = header.name,
                        type = renderedType,
                        definitionAccess = definitionAccess,
                        presence = header.presence
                    )
            }
        }
        ClientOutput(
            variantName = variantNames[index],
            definitionAccess = outputAccess,
            carriesStatus = carriesStatus,
            bodies = bodies,
            allowsNoBody = output.bodies.values.any { body -> body is NoBody },
            headers = headers,
            fixedHeaders = fixedHeaders
        )
    }
}
