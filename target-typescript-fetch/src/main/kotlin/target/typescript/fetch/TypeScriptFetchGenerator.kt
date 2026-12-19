package dev.akif.tapik.target.typescript.fetch

import dev.akif.tapik.*
import dev.akif.tapik.common.client.ClientEndpointModel
import dev.akif.tapik.common.client.ClientOutput
import dev.akif.tapik.common.client.ClientOutputHeader
import dev.akif.tapik.common.client.ClientWireParameter
import dev.akif.tapik.common.client.clientApiModel
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.uniqueKotlinName

/** Names exported by one generated API file. */
internal class TypeScriptApiNames(
    val prefix: String,
    val clientInterface: String,
    val clientClass: String,
    val exported: List<String>
)

/**
 * Renders one API's TypeScript file: request and response types, the client interface, and its fetch implementation.
 *
 * @param compiled API to render.
 * @param models collector of the named schemas reached by the API.
 */
internal class TypeScriptFetchGenerator(
    private val compiled: CompiledApi,
    private val models: TypeScriptModels
) {
    private val model = clientApiModel(compiled, TARGET_NAME)
    private val prefix =
        compiled.value.javaClass.simpleName
            .typeScriptIdentifier()
    private val exported = mutableListOf<String>()

    /** Runtime functions referenced by the rendered code, imported from `runtime.ts`. */
    private val runtime = mutableSetOf<String>()

    /** Name of the client's options property, distinct from every endpoint method name. */
    private val optionsProperty =
        uniqueKotlinName("options", model.endpoints.mapTo(mutableSetOf()) { it.methodName.unquoted() })

    /** Names exported by [source], available after it has been rendered. */
    val names: TypeScriptApiNames
        get() = TypeScriptApiNames(prefix, clientInterface, clientClass, exported.toList())

    private val clientInterface = "${prefix}Client"
    private val clientClass = "Fetch${prefix}Client"

    /** Renders the API file. */
    fun source(): String {
        val endpoints =
            model.endpoints.zip(compiled.endpoints).map { (endpoint, compiledEndpoint) ->
                RenderedEndpoint(endpoint, compiledEndpoint.value)
            }
        val types = endpoints.joinToString("") { endpoint -> endpoint.types() }
        exported += clientInterface
        exported += clientClass
        val body = body(endpoints)
        val runtime = runtime.sorted()
        return buildString {
            appendLine(GENERATED_HEADER)
            appendLine()
            if ("$MODELS_NAMESPACE." in types) appendLine("import type * as $MODELS_NAMESPACE from \"./models.js\";")
            val imports = "import { ${runtime.joinToString(", ")} } from \"./runtime.js\";"
            if (imports.length <= MAX_LINE) {
                appendLine(imports)
            } else {
                appendLine("import {")
                runtime.forEach { function -> appendLine("  $function,") }
                appendLine("} from \"./runtime.js\";")
            }
            appendLine("import type { FetchClientOptions } from \"./runtime.js\";")
            append(types)
            append(body)
        }
    }

    private fun body(endpoints: List<RenderedEndpoint>): String =
        buildString {
            appendLine()
            appendLine("/** Client for the ${compiled.value.apiId} API. */")
            appendLine("export interface $clientInterface {")
            endpoints.forEachIndexed { index, endpoint ->
                if (index > 0) appendLine()
                append(endpoint.interfaceMethod())
            }
            appendLine("}")
            appendLine()
            appendLine("/** Calls the ${compiled.value.apiId} API with `fetch`. */")
            appendLine("export class $clientClass implements $clientInterface {")
            appendLine("  private readonly $optionsProperty: FetchClientOptions;")
            appendLine()
            appendLine("  constructor(options: FetchClientOptions) {")
            appendLine("    this.$optionsProperty = options;")
            appendLine("  }")
            endpoints.forEach { endpoint ->
                appendLine()
                append(endpoint.implementation())
            }
            appendLine("}")
        }

    private inner class RenderedEndpoint(
        private val endpoint: ClientEndpointModel,
        private val value: Endpoint<*, *, *, *, *, *>
    ) {
        private val id = endpoint.id
        private val methodName = endpoint.methodName.unquoted()

        /** Class member key: a computed key for `constructor`, which would otherwise declare the class constructor. */
        private val memberKey = if (methodName == "constructor") "[${methodName.typeScriptString()}]" else methodName
        private val requestType = prefix + methodName.replaceFirstChar(Char::uppercaseChar) + "Request"
        private val responseType = prefix + endpoint.responseName
        private val fields = requestFields()
        private val contentTypeField: String? =
            endpoint.body
                ?.takeIf { body -> body.alternatives.size > 1 }
                ?.let {
                    uniqueKotlinName(
                        "contentType",
                        endpoint.parameters.mapTo(mutableSetOf()) { it.name.unquoted() }
                    )
                }

        fun types(): String =
            buildString {
                if (fields.isNotEmpty()) {
                    exported += requestType
                    appendLine()
                    appendLine("/** Request of $id. */")
                    appendLine("export interface $requestType {")
                    fields.forEach { field ->
                        appendLine("  ${field.name}${if (field.optional) "?" else ""}: ${field.type};")
                    }
                    contentTypeField?.let { name ->
                        val mediaTypes =
                            requestBodies().joinToString(
                                " | "
                            ) { body -> body.mediaType.value.typeScriptString() }
                        appendLine("  $name?: $mediaTypes;")
                    }
                    appendLine("}")
                }
                exported += responseType
                appendLine()
                appendLine("/** Response of $id. */")
                val variants =
                    endpoint.outputs.zip(outputs()).map { (output, definition) ->
                        variantType(output, definition)
                    }
                if (variants.size == 1) {
                    appendLine("export type $responseType = ${variants.single()};")
                } else {
                    appendLine("export type $responseType =")
                    variants.forEachIndexed { index, variant ->
                        append("  | $variant")
                        appendLine(if (index == variants.lastIndex) ";" else "")
                    }
                }
            }

        fun interfaceMethod(): String =
            buildString {
                value.documentation.summary?.let { summary -> appendLine("  /** ${summary.jsDoc()} */") }
                appendLine("  $methodName(${parameters(defaults = false)}): Promise<$responseType>;")
            }

        fun implementation(): String =
            buildString {
                value.documentation.summary?.let { summary -> appendLine("  /** ${summary.jsDoc()} */") }
                appendLine("  async $memberKey(${parameters(defaults = true)}): Promise<$responseType> {")
                appendLine("    const query: [string, string][] = [];")
                appendLine("    const headers: [string, string][] = [];")
                queries().forEach { (parameter, query) -> append(queryEncoding(parameter, query)) }
                headerDefinitions().forEach { (parameter, header) -> append(headerEncoding(parameter, header)) }
                append(bodyEncoding())
                appendLine("    const response = await ${use("send")}(")
                appendLine("      this.$optionsProperty,")
                appendLine("      {")
                appendLine("        endpointId: ${id.typeScriptString()},")
                appendLine("        method: ${value.method.name.typeScriptString()},")
                appendLine("        path: [${pathSegments()}],")
                appendLine("        query,")
                appendLine("        headers,")
                endpoint.body?.let { body ->
                    appendLine(
                        if (body.optional) "        ...(body === undefined ? {} : { body })," else "        body,"
                    )
                }
                appendLine("      },")
                appendLine("      init,")
                appendLine("    );")
                append(decoding())
                appendLine("  }")
            }

        private fun parameters(defaults: Boolean): String {
            val init = "init?: RequestInit"
            if (fields.isEmpty()) return init
            val request =
                when {
                    fields.all(RequestField::optional) && defaults -> "request: $requestType = {}"
                    fields.all(RequestField::optional) -> "request?: $requestType"
                    else -> "request: $requestType"
                }
            return "$request, $init"
        }

        private fun requestFields(): List<RequestField> {
            val wire =
                buildMap<String, Pair<ClientWireParameter, Any>> {
                    endpoint.paths.zip(value.uri.paths.values).forEach { (parameter, path) ->
                        put(
                            parameter.name!!,
                            parameter to path
                        )
                    }
                    endpoint.queries.zip(value.uri.queries.values).forEach { (parameter, query) ->
                        put(parameter.name!!, parameter to query)
                    }
                    endpoint.headers.zip(value.headers.values).forEach { (parameter, header) ->
                        parameter.name?.let { name -> put(name, parameter to header) }
                    }
                }
            return endpoint.parameters.map { parameter ->
                val name = parameter.name.unquoted()
                val body = endpoint.body
                if (body != null && parameter.name == body.name) {
                    RequestField(name, requestBodyType(), body.optional)
                } else {
                    val (wireParameter, definition) = wire.getValue(parameter.name)
                    RequestField(name, fieldType(wireParameter, definition), wireParameter.presence !== Required)
                }
            }
        }

        private fun fieldType(
            parameter: ClientWireParameter,
            definition: Any
        ): String =
            when (definition) {
                is RemainingPath -> "string[]"
                is PathVariable<*> -> scalarType(definition.format.schema, "path '${definition.name}'")
                is QueryParameter<*, *> -> scalarType(definition.format.schema, "query '${definition.name}'")
                is RepeatedQueryParameter<*, *> -> {
                    val element = repeatedElement(definition)
                    val type = scalarType(element, "query '${definition.name}'")
                    if (type.all { it.isLetterOrDigit() || it == '.' || it == '_' }) "$type[]" else "Array<$type>"
                }
                is Header<*, *> -> scalarType(definition.format.schema, "header '${definition.name}'")
                else -> error("$id has unsupported input '${parameter.wireName}'")
            }

        private fun scalarType(
            schema: Schema,
            location: String
        ): String {
            encoder(schema, location)
            return models.type(schema, "$id $location")
        }

        private fun requestBodies(): List<Body<*>> =
            (value.input as? BodyInput<*>)
                ?.bodies
                ?.values
                ?.filterIsInstance<Body<*>>()
                .orEmpty()

        private fun requestBodyType(): String {
            val types =
                requestBodies().map { body ->
                    bodyEncoder(body, "request body")
                    models.type(body.format.schema, "$id request body ${body.mediaType.value}")
                }
            require(types.distinct().size == 1) {
                "$id request body representations must share one TypeScript type, " +
                    "but were ${types.distinct().joinToString()}"
            }
            return types.first()
        }

        private fun queries(): List<Pair<ClientWireParameter, Query>> = endpoint.queries.zip(value.uri.queries.values)

        private fun headerDefinitions(): List<Pair<ClientWireParameter, Header<*, *>>> =
            endpoint.headers.zip(value.headers.values.map { it })

        private fun queryEncoding(
            parameter: ClientWireParameter,
            query: Query
        ): String {
            val access = "request.${parameter.name!!.unquoted()}"
            val name = query.name.typeScriptString()
            return when (query) {
                is QueryParameter<*, *> -> {
                    val encode = encoder(query.format.schema, "query '${query.name}'")
                    when (val presence = query.presence) {
                        Required -> "    query.push([$name, ${encode(access)}]);\n"
                        Optional -> "    if ($access !== undefined) query.push([$name, ${encode(access)}]);\n"
                        is Default<*> -> {
                            val default = query.format.encodeAny(presence.value).typeScriptString()
                            "    query.push([$name, $access === undefined ? $default : ${encode(access)}]);\n"
                        }
                        is Fixed<*> -> error("$id query '${query.name}' cannot be fixed")
                    }
                }
                is RepeatedQueryParameter<*, *> -> {
                    val encode = encoder(repeatedElement(query), "query '${query.name}'")
                    val push = "for (const value of $access) query.push([$name, ${encode("value")}]);"
                    when (val presence = query.presence) {
                        Required -> "    $push\n"
                        Optional -> "    if ($access !== undefined) $push\n"
                        is Default<*> -> {
                            @Suppress("UNCHECKED_CAST")
                            val defaults =
                                (query.format as Format<Any, List<String>>).encode(presence.value)
                            val literal = defaults.joinToString(prefix = "[", postfix = "]") { it.typeScriptString() }
                            "    if ($access === undefined) " +
                                "for (const value of $literal) query.push([$name, value]);\n" +
                                "    else $push\n"
                        }
                        is Fixed<*> -> error("$id query '${query.name}' cannot be fixed")
                    }
                }
            }
        }

        private fun headerEncoding(
            parameter: ClientWireParameter,
            header: Header<*, *>
        ): String {
            val name = header.name.typeScriptString()
            if (header.presence is Fixed<*>) {
                val fixed = header.format.encodeAny((header.presence as Fixed<*>).value)
                return "    headers.push([$name, ${fixed.typeScriptString()}]);\n"
            }
            val access = "request.${parameter.name!!.unquoted()}"
            val encode = encoder(header.format.schema, "header '${header.name}'")
            return when (val presence = header.presence) {
                Required -> "    headers.push([$name, ${encode(access)}]);\n"
                Optional -> "    if ($access !== undefined) headers.push([$name, ${encode(access)}]);\n"
                is Default<*> -> {
                    val default = header.format.encodeAny(presence.value).typeScriptString()
                    "    headers.push([$name, $access === undefined ? $default : ${encode(access)}]);\n"
                }
                is Fixed<*> -> error("unreachable")
            }
        }

        private fun bodyEncoding(): String {
            val body = endpoint.body ?: return ""
            val access = "request.${body.name.unquoted()}"
            val bodies = requestBodies()
            return buildString {
                val contentType =
                    contentTypeField?.let { field ->
                        "request.$field ?? ${bodies.first().mediaType.value.typeScriptString()}"
                    }
                        ?: bodies
                            .single()
                            .mediaType.value
                            .typeScriptString()
                appendLine("    const contentType = $contentType;")
                val encoders = bodies.map { candidate -> bodyEncoder(candidate, "request body")(access) }
                val encoded =
                    if (encoders.distinct().size == 1) {
                        encoders.first()
                    } else {
                        bodies.zip(encoders).dropLast(1).foldRight(encoders.last()) { (candidate, encoder), rest ->
                            "contentType === ${candidate.mediaType.value.typeScriptString()} ? $encoder : $rest"
                        }
                    }
                val content = "{ contentType, content: $encoded }"
                if (body.optional) {
                    appendLine("    const body = $access === undefined ? undefined : $content;")
                } else {
                    appendLine("    const body = $content;")
                }
            }
        }

        private fun pathSegments(): String =
            value.uri.segments.joinToString(", ") { segment ->
                when (segment) {
                    is PathSegment.Literal -> segment.value.typeScriptString()
                    is RemainingPath -> {
                        val parameter = endpoint.paths.first { it.wireName == segment.name }
                        "...request.${parameter.name!!.unquoted()}.map(${use("encodeComponent")})"
                    }
                    is PathVariable<*> -> {
                        val parameter = endpoint.paths.first { it.wireName == segment.name }
                        val encode = encoder(segment.format.schema, "path '${segment.name}'")
                        "${use("encodeComponent")}(${encode("request.${parameter.name!!.unquoted()}")})"
                    }
                }
            }

        private fun outputs(): List<Output<*, *, *>> =
            value.outputs.values.map { alternative ->
                alternative as? Output<*, *, *>
                    ?: throw IllegalArgumentException("$id has unsupported output '${alternative::class.simpleName}'")
            }

        private fun variantType(
            output: ClientOutput,
            definition: Output<*, *, *>
        ): String {
            val members =
                buildList {
                    add("kind: ${output.variantName.typeScriptString()}")
                    add("status: ${statusType(definition.matcher)}")
                    if (output.bodies.isNotEmpty()) {
                        val types = outputBodies(definition).map { body -> outputBodyType(body) }.distinct()
                        val type = types.joinToString(" | ")
                        add("body: " + if (output.allowsNoBody) "$type | undefined" else type)
                    }
                    if (output.headers.isNotEmpty()) {
                        val headers =
                            output.headers.joinToString("; ") { header ->
                                val definitionHeader = definition.outputHeader(header)
                                val type =
                                    scalarType(definitionHeader.format.schema, "response header '${header.wireName}'")
                                "${header.name.unquoted()}: " +
                                    if (header.presence === Optional) "$type | undefined" else type
                            }
                        add("headers: { $headers }")
                    }
                }
            val inline = members.joinToString(prefix = "{ ", separator = "; ", postfix = " }")
            if (inline.length <= MAX_LINE - 4) return inline
            return members.joinToString(
                prefix = "{\n",
                separator = "",
                postfix = "    }"
            ) { member -> "      $member;\n" }
        }

        private fun outputBodies(definition: Output<*, *, *>): List<Body<*>> =
            definition.bodies.values.filterIsInstance<Body<*>>()

        private fun outputBodyType(body: Body<*>): String {
            bodyDecoder(body, "response body")
            return models.type(body.format.schema, "$id response body ${body.mediaType.value}")
        }

        private fun statusType(matcher: StatusMatcher): String =
            when (matcher) {
                is ExactStatus -> matcher.status.code.toString()
                is StatusSet -> matcher.statuses.sortedBy(Status::code).joinToString(" | ") { it.code.toString() }
                is StatusRange -> "number"
                is CustomStatus ->
                    throw IllegalArgumentException(
                        "$id uses custom status matcher '${matcher.description}', which $TARGET_NAME cannot evaluate"
                    )
            }

        private fun statusCondition(matcher: StatusMatcher): String =
            when (matcher) {
                is ExactStatus -> "response.status === ${matcher.status.code}"
                is StatusSet ->
                    matcher.statuses.sortedBy(Status::code).joinToString(" || ") { "response.status === ${it.code}" }
                is StatusRange ->
                    "response.status >= ${matcher.range.first} && " +
                        "response.status <= ${matcher.range.last}"
                is CustomStatus -> error("unreachable")
            }

        private fun decoding(): String =
            buildString {
                endpoint.outputs.zip(outputs()).forEach { (output, definition) ->
                    appendLine("    if (${statusCondition(definition.matcher)}) {")
                    definition.headers.values.filter { header -> header.presence is Fixed<*> }.forEach { header ->
                        val fixed = header.format.encodeAny((header.presence as Fixed<*>).value)
                        appendLine(
                            "      ${use("requireFixedHeader")}(${id.typeScriptString()}, response, " +
                                "${header.name.typeScriptString()}, " +
                                "${fixed.typeScriptString()});"
                        )
                    }
                    val bodies = outputBodies(definition)
                    val offered =
                        bodies.joinToString(
                            ", ",
                            prefix = "[",
                            postfix = "]"
                        ) { it.mediaType.value.typeScriptString() }
                    val selection =
                        "${use("selectBody")}(${id.typeScriptString()}, response, $offered, ${output.allowsNoBody}, " +
                            "${output.declaresContentType})"
                    val indexed = bodies.size > 1 || (bodies.isNotEmpty() && output.allowsNoBody)
                    if (indexed) {
                        appendLine("      const index = $selection;")
                    } else {
                        appendLine("      $selection;")
                    }
                    val members =
                        buildList {
                            add("kind: ${output.variantName.typeScriptString()}")
                            add("status: ${statusValue(definition.matcher)}")
                            if (bodies.isNotEmpty()) {
                                val last = if (output.allowsNoBody) "undefined" else null
                                val alternatives =
                                    bodies.map { body ->
                                        bodyDecoder(body, "response body")("response.body")
                                    }
                                val expression =
                                    if (indexed) {
                                        val conditional = if (last == null) alternatives.dropLast(1) else alternatives
                                        conditional.withIndex().toList().foldRight(last ?: alternatives.last()) {
                                            (index, decoded),
                                            rest
                                            ->
                                            "index === $index ? $decoded : $rest"
                                        }
                                    } else {
                                        alternatives.single()
                                    }
                                add("body: $expression")
                            }
                            if (output.headers.isNotEmpty()) {
                                val decoded = output.headers.map { header -> headerDecoding(header, definition) }
                                val inline = "headers: { ${decoded.joinToString(", ")} }"
                                if (inline.length <= MAX_LINE - 8) {
                                    add(inline)
                                } else {
                                    add(decoded.joinToString("", "headers: {\n", "        }") { "          $it,\n" })
                                }
                            }
                        }
                    val literal = "      return { ${members.joinToString(", ")} };"
                    if (literal.length <= MAX_LINE) {
                        appendLine(literal)
                    } else {
                        appendLine("      return {")
                        members.forEach { member -> appendLine("        $member,") }
                        appendLine("      };")
                    }
                    appendLine("    }")
                }
                appendLine(
                    "    return ${use("unexpected")}(${id.typeScriptString()}, response, " +
                        "`status \${response.status} matches no output`);"
                )
            }

        private fun statusValue(matcher: StatusMatcher): String =
            when (matcher) {
                is ExactStatus -> matcher.status.code.toString()
                is StatusSet -> "response.status as ${statusType(matcher)}"
                else -> "response.status"
            }

        private fun headerDecoding(
            header: ClientOutputHeader,
            definition: Output<*, *, *>
        ): String {
            val runtimeHeader = definition.outputHeader(header)
            val name = header.wireName.typeScriptString()
            val description = "response header ${header.wireName}"
            val decode = textDecoder(runtimeHeader.format.schema, description)
            val field = header.name.unquoted()
            return when (val presence = header.presence) {
                Required -> "$field: ${decode("${use("requiredHeader")}(${id.typeScriptString()}, response, $name)")}"
                Optional -> {
                    val optional = "${use("optionalHeader")}(response, $name)"
                    if (decode("text") == "text") {
                        "$field: $optional"
                    } else {
                        "$field: ${use("decodeOptional")}($optional, (text) => ${decode("text")})"
                    }
                }
                is Default<*> -> {
                    val default = runtimeHeader.format.encodeAny(presence.value).typeScriptString()
                    "$field: ${decode("(${use("optionalHeader")}(response, $name) ?? $default)")}"
                }
                is Fixed<*> -> error("unreachable")
            }
        }

        private fun encoder(
            schema: Schema,
            location: String
        ): (String) -> String =
            when (val scalar = schema.scalar()) {
                is ScalarSchema ->
                    if (scalar.type == SchemaType.STRING) {
                        { value -> value }
                    } else {
                        { value -> "String($value)" }
                    }
                is EnumSchema -> { value -> value }
                else ->
                    throw IllegalArgumentException(
                        "$id $location uses ${schema::class.simpleName}, " +
                            "which $TARGET_NAME cannot encode as text"
                    )
            }

        private fun textDecoder(
            schema: Schema,
            description: String
        ): (String) -> String {
            val endpointId = id.typeScriptString()
            val label = description.typeScriptString()
            return when (val scalar = schema.scalar()) {
                is ScalarSchema ->
                    when (scalar.type) {
                        SchemaType.STRING -> { text -> text }
                        SchemaType.INTEGER -> { text ->
                            "${use("decodeInteger")}($endpointId, response, $text, $label)"
                        }
                        SchemaType.NUMBER -> { text -> "${use("decodeNumber")}($endpointId, response, $text, $label)" }
                        SchemaType.BOOLEAN -> { text ->
                            "${use("decodeBoolean")}($endpointId, response, $text, $label)"
                        }
                    }
                is EnumSchema -> {
                    val values =
                        scalar.values.joinToString(
                            ", ",
                            prefix = "[",
                            postfix = "] as const"
                        ) { it.typeScriptString() }
                    return { text -> "${use("decodeEnum")}($endpointId, response, $text, $values, $label)" }
                }
                else ->
                    throw IllegalArgumentException(
                        "$id $description uses ${schema::class.simpleName}, " +
                            "which $TARGET_NAME cannot decode from text"
                    )
            }
        }

        private fun bodyEncoder(
            body: Body<*>,
            location: String
        ): (String) -> String =
            if (body.mediaType.isJson()) {
                { value -> "JSON.stringify($value)" }
            } else {
                encoder(body.format.schema, "$location ${body.mediaType.value}")
            }

        private fun bodyDecoder(
            body: Body<*>,
            location: String
        ): (String) -> String =
            if (body.mediaType.isJson()) {
                val type = models.type(body.format.schema, "$id $location ${body.mediaType.value}")
                val decode: (String) -> String = { _ ->
                    "${use("decodeJson")}(${id.typeScriptString()}, response) as $type"
                }
                decode
            } else {
                textDecoder(body.format.schema, "$location ${body.mediaType.value}")
            }

        private fun Schema.scalar(): Schema? =
            when (this) {
                is ScalarSchema, is EnumSchema -> this
                else -> null
            }

        private fun repeatedElement(query: RepeatedQueryParameter<*, *>): Schema =
            (query.format.schema as? ArraySchema)?.items
                ?: throw IllegalArgumentException("$id repeated query '${query.name}' must have an array schema")
    }

    /** Records [function] as imported from `runtime.ts` and returns its name, for code that calls it. */
    private fun use(function: String): String {
        runtime += function
        return function
    }

    private data class RequestField(
        val name: String,
        val type: String,
        val optional: Boolean
    )
}

private fun Output<*, *, *>.outputHeader(header: ClientOutputHeader): Header<*, *> =
    headers.values.first { definition -> definition.name == header.wireName }

private fun String.unquoted(): String = removeSurrounding("`")

private fun String.jsDoc(): String = replace("*/", "*\\/")

private const val MAX_LINE: Int = 110

@Suppress("UNCHECKED_CAST")
private fun Format<*, String>.encodeAny(value: Any): String = (this as Format<Any, String>).encode(value)

/** Whether this media type is JSON: `application/json` or a `+json` suffix. */
internal fun MediaType.isJson(): Boolean {
    val essence = value.substringBefore(';').lowercase()
    return essence == "application/json" || essence.substringAfter('/').endsWith("+json")
}
