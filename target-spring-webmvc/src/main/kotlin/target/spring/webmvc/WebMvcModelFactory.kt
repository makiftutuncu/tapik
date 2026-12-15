package dev.akif.tapik.target.spring.webmvc

import dev.akif.tapik.Method
import dev.akif.tapik.common.plugin.CompiledApi
import dev.akif.tapik.common.plugin.uniqueKotlinName
import dev.akif.tapik.common.server.serverApiModel
import dev.akif.tapik.id

internal fun webMvcApiModel(
    compiled: CompiledApi,
    packageName: String,
    serverName: String,
    controllerName: String
): WebMvcApiModel {
    compiled.endpoints.forEach { endpoint ->
        val method = endpoint.value.method
        require(method != Method.CONNECT && method != Method.QUERY) {
            "${endpoint.value.id} uses $method, which Spring WebMVC cannot map"
        }
    }
    val server = serverApiModel(compiled, TARGET_NAME)
    val mappingNames = mutableSetOf<String>()
    return WebMvcApiModel(
        packageName = packageName,
        serverName = serverName,
        controllerName = controllerName,
        server = server,
        endpoints =
            server.endpoints.map { endpoint ->
                WebMvcEndpointModel(
                    server = endpoint,
                    mappingName = uniqueKotlinName(endpoint.handlerName.removeSurrounding("`"), mappingNames),
                    repeatedQueriesParameter =
                        if (endpoint.queries.any { query -> query.repeated }) {
                            uniqueKotlinName("queryParameters", endpoint.reservedRawNames.toMutableSet())
                        } else {
                            null
                        }
                )
            }
    )
}

private const val TARGET_NAME: String = "Spring WebMVC"
