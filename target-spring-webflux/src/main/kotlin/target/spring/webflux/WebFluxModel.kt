package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.common.server.ServerApiModel
import dev.akif.tapik.common.server.ServerEndpointModel

/** The shared server model plus Spring WebFlux type names. */
internal class WebFluxApiModel(
    val packageName: String,
    val serverName: String,
    val controllerName: String,
    val server: ServerApiModel,
    val endpoints: List<WebFluxEndpointModel>
) {
    val apiType: String get() = server.apiType

    val apiProperty: String get() = server.apiProperty

    val apiDefault: String? get() = server.apiDefault
}

/**
 * The shared endpoint model plus Spring WebFlux names: the adapter mapping method and, when the endpoint has repeated
 * queries, the `MultiValueMap` parameter that preserves raw query occurrences.
 */
internal class WebFluxEndpointModel(
    val server: ServerEndpointModel,
    val mappingName: String,
    val repeatedQueriesParameter: String?
) {
    val id get() = server.id
    val endpointAccess get() = server.endpointAccess
    val handlerName get() = server.handlerName
    val summary get() = server.summary
    val method get() = server.method
    val responseName get() = server.responseName
    val pathTemplate get() = server.pathTemplate
    val paths get() = server.paths
    val queries get() = server.queries
    val headers get() = server.headers
    val body get() = server.body
    val handlerParameters get() = server.handlerParameters
    val outputs get() = server.outputs
    val acceptParameter get() = server.acceptName
}
