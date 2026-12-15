package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.Method
import dev.akif.tapik.Output
import dev.akif.tapik.common.plugin.CompiledApi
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
 * Ktor route path and method.
 */
internal class KtorEndpointModel(
    val server: ServerEndpointModel,
    val adapterName: String,
    val ktorPath: String,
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
    val server = serverApiModel(compiled, TARGET_NAME)
    val adapterNames = (RUNTIME_FUNCTIONS + routesName).toMutableSet()
    return KtorApiModel(
        packageName = packageName,
        serverName = serverName,
        routesName = routesName,
        server = server,
        endpoints =
            server.endpoints.map { endpoint ->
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
                    ktorPath = endpoint.pathTemplate.replace(REMAINING_PATH, "{$1...}"),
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

private val REMAINING_PATH: Regex = Regex("""\{\*([^}]+)}""")

private val KTOR_MANAGED_RESPONSE_HEADERS: List<String> = listOf("Transfer-Encoding", "Upgrade")

private val RUNTIME_FUNCTIONS: Set<String> =
    setOf(
        "decodeRequest",
        "handleTapikCall",
        "ktorBadRequest",
        "ktorNotAcceptable",
        "ktorUnsupportedMediaType",
        "matchesRequestMediaType",
        "receiveTapikBody",
        "requireKtorInput",
        "respondTapik",
        "route",
        "selectResponseMediaType"
    )

private const val TARGET_NAME: String = "Ktor"
