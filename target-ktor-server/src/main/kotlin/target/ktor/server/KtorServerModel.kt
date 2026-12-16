package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.Method
import dev.akif.tapik.Output
import dev.akif.tapik.PathSegment
import dev.akif.tapik.PathVariable
import dev.akif.tapik.RemainingPath
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.pathTemplate
import dev.akif.tapik.common.plugin.uniqueKotlinName
import dev.akif.tapik.common.plugin.upperCamel
import dev.akif.tapik.common.server.ServerApiModel
import dev.akif.tapik.common.server.ServerEndpointModel
import dev.akif.tapik.common.server.serverApiModel
import dev.akif.tapik.id

/** The shared server model plus Ktor declaration names. */
internal class KtorApiModel(
    val packageName: String,
    val serverName: String,
    val routesName: String,
    val server: ServerApiModel,
    val endpoints: List<KtorEndpointModel>
)

/**
 * The shared endpoint model plus Ktor names: the file-private adapter function, its collision-free locals, and the
 * Ktor route path and method. [ktorPath] is `null` for the root path, which registers on the receiving route itself.
 * [pathKeys] are the Ktor capture keys of the endpoint's path values, parallel to [ServerEndpointModel.paths].
 */
internal class KtorEndpointModel(
    val server: ServerEndpointModel,
    val adapterName: String,
    val ktorPath: String?,
    val pathKeys: List<String>,
    val ktorMethod: String,
    val handlerLocal: String,
    val callLocal: String,
    val responseLocal: String,
    val headersLocal: String,
    val encodedBodyLocal: String
)

internal fun ktorApiModel(
    compiled: CompiledApi,
    packageName: String,
    serverName: String,
    routesName: String
): KtorApiModel {
    compiled.endpoints.forEach { endpoint ->
        validateKtorPath(endpoint.value.id, endpoint.value.uri.segments)
        endpoint.value.outputs.values.forEachIndexed { index, output ->
            (output as? Output<*, *, *>)?.headers?.values?.forEach { header ->
                KTOR_MANAGED_RESPONSE_HEADERS
                    .firstOrNull { managed -> managed.equals(header.name, ignoreCase = true) }
                    ?.let { managed ->
                        throw IllegalArgumentException(
                            "${endpoint.value.id} output ${index + 1} declares $managed, which is managed by $TARGET_NAME"
                        )
                    }
            }
        }
    }
    validateDistinctRoutes(compiled)
    val server = serverApiModel(compiled, TARGET_NAME)
    val adapterNames = (RUNTIME_FUNCTIONS + routesName).toMutableSet()
    return KtorApiModel(
        packageName = packageName,
        serverName = serverName,
        routesName = routesName,
        server = server,
        endpoints =
            server.endpoints.zip(compiled.endpoints).map { (endpoint, compiledEndpoint) ->
                val route = ktorRoute(compiledEndpoint.value.uri.segments)
                check(route.pathKeys.size == endpoint.paths.size) {
                    "${endpoint.id} has ${endpoint.paths.size} path values but ${route.pathKeys.size} path captures"
                }
                val locals =
                    buildSet {
                        add(server.apiProperty)
                        addAll(endpoint.reservedRawNames)
                        addAll(endpoint.handlerParameters.map { parameter -> parameter.name })
                        addAll(endpoint.paths.map { path -> path.name })
                        endpoint.body?.let { body -> add(body.name) }
                    }.toMutableSet()
                KtorEndpointModel(
                    server = endpoint,
                    adapterName =
                        uniqueKotlinName(
                            "handle" + endpoint.handlerName.removeSurrounding("`").upperCamel(),
                            adapterNames
                        ),
                    ktorPath = route.path,
                    pathKeys = route.pathKeys,
                    ktorMethod = endpoint.method.ktorMethodExpression(),
                    handlerLocal = uniqueKotlinName("handler", locals),
                    callLocal = uniqueKotlinName("call", locals),
                    responseLocal = uniqueKotlinName("response", locals),
                    headersLocal = uniqueKotlinName("headers", locals),
                    encodedBodyLocal = uniqueKotlinName("encodedBody", locals)
                )
            }
    )
}

private fun validateKtorPath(
    endpointId: String,
    segments: List<PathSegment>
) {
    segments.filterIsInstance<PathSegment.Literal>().forEach { segment ->
        val literal = segment.value
        require(
            literal.hasValidPercentEncoding() &&
                literal.decodePercentEncoding() != "*" &&
                !('{' in literal && '}' in literal)
        ) {
            "$endpointId literal path segment '$literal' has a different meaning in a $TARGET_NAME route path"
        }
    }
}

/**
 * The Ktor route path of an endpoint and the capture key of each of its path values.
 *
 * Capture keys are synthetic and indexed, rather than the declared names, because Ktor merges captures of the whole
 * route chain by case-insensitive name: a declared name could otherwise pick up a capture of an enclosing route.
 */
private class KtorRoute(
    val path: String?,
    val pathKeys: List<String>
)

private fun ktorRoute(segments: List<PathSegment>): KtorRoute {
    val pathKeys = mutableListOf<String>()
    val rendered =
        segments.map { segment ->
            when (segment) {
                is PathSegment.Literal -> segment.value
                is PathVariable<*> -> "{${pathKey(pathKeys)}}"
                is RemainingPath -> "{${pathKey(pathKeys)}...}"
            }
        }
    return KtorRoute(
        path = rendered.takeIf { it.isNotEmpty() }?.joinToString(separator = "/", prefix = "/"),
        pathKeys = pathKeys
    )
}

private fun pathKey(pathKeys: MutableList<String>): String = "$PATH_KEY_PREFIX${pathKeys.size + 1}".also(pathKeys::add)

/**
 * Rejects endpoints that Ktor would register on the same method and route, because Ktor runs only the first handler
 * that responds and query or header declarations do not distinguish routes.
 */
private fun validateDistinctRoutes(compiled: CompiledApi) {
    val registered = mutableMapOf<List<String>, String>()
    compiled.endpoints.forEach { endpoint ->
        val value = endpoint.value
        val shape =
            listOf(value.method.name) +
                value.uri.segments.map { segment ->
                    when (segment) {
                        is PathSegment.Literal -> "=" + segment.value.decodePercentEncoding()
                        is PathVariable<*> -> "{}"
                        is RemainingPath -> "{...}"
                    }
                }
        registered.putIfAbsent(shape, value.id)?.let { first ->
            throw IllegalArgumentException(
                "${value.id} registers the same $TARGET_NAME route as $first: ${value.method.name} ${value.uri.pathTemplate()}"
            )
        }
    }
}

private fun String.hasValidPercentEncoding(): Boolean =
    indices.filter { index -> this[index] == '%' }.all { index ->
        index + 2 < length && this[index + 1].isHexDigit() && this[index + 2].isHexDigit()
    }

private fun String.decodePercentEncoding(): String {
    if ('%' !in this) return this
    val bytes = java.io.ByteArrayOutputStream()
    var index = 0
    while (index < length) {
        if (this[index] == '%') {
            bytes.write(substring(index + 1, index + 3).toInt(16))
            index += 3
        } else {
            val end = indexOf('%', index).takeIf { it >= 0 } ?: length
            bytes.writeBytes(substring(index, end).encodeToByteArray())
            index = end
        }
    }
    return bytes.toByteArray().decodeToString()
}

private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

private fun Method.ktorMethodExpression(): String =
    when (this) {
        Method.GET -> "io.ktor.http.HttpMethod.Get"
        Method.POST -> "io.ktor.http.HttpMethod.Post"
        Method.PUT -> "io.ktor.http.HttpMethod.Put"
        Method.PATCH -> "io.ktor.http.HttpMethod.Patch"
        Method.DELETE -> "io.ktor.http.HttpMethod.Delete"
        Method.HEAD -> "io.ktor.http.HttpMethod.Head"
        Method.OPTIONS -> "io.ktor.http.HttpMethod.Options"
        Method.TRACE -> "io.ktor.http.HttpMethod.Trace"
        Method.QUERY -> "io.ktor.http.HttpMethod.Query"
        Method.CONNECT -> "io.ktor.http.HttpMethod.parse(\"CONNECT\")"
    }

private const val PATH_KEY_PREFIX: String = "tapik.path"

private val KTOR_MANAGED_RESPONSE_HEADERS: List<String> = listOf("Transfer-Encoding", "Upgrade")

private val RUNTIME_FUNCTIONS: Set<String> =
    setOf(
        "decodeRequest",
        "handleTapikCall",
        "isTapikBodyEmpty",
        "joinKtorRemainingPath",
        "ktorAccept",
        "ktorBadRequest",
        "ktorContentType",
        "ktorNotAcceptable",
        "ktorQueryValues",
        "ktorUnsupportedMediaType",
        "matchesRequestMediaType",
        "method",
        "receiveTapikBody",
        "requireKtorFixedHeader",
        "requireKtorInput",
        "respondTapik",
        "route",
        "selectResponseMediaType"
    )

private const val TARGET_NAME: String = "Ktor"
