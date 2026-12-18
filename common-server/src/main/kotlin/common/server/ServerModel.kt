package dev.akif.tapik.common.server

import dev.akif.tapik.Method
import dev.akif.tapik.Presence
import dev.akif.tapik.common.plugin.KotlinSourceType

/**
 * Framework-free server generation model of one compiled API.
 *
 * Server targets render their handler interface and adapters from this model. It holds Kotlin expressions that reach
 * endpoint values, never copies of endpoint definitions.
 *
 * @property apiType fully qualified Kotlin type of the API.
 * @property apiProperty handler property name exposing the API value.
 * @property apiDefault Kotlin reference to the API `object` the API property defaults to, or `null` when the API
 * is created from a class and implementations supply it.
 */
class ServerApiModel internal constructor(
    val apiType: String,
    val apiProperty: String,
    val apiDefault: String?,
    endpoints: List<ServerEndpointModel>
) {
    /** Endpoint models in API declaration order. */
    val endpoints: List<ServerEndpointModel> = endpoints.snapshotList()

    override fun toString(): String =
        "ServerApiModel(apiType=$apiType, apiProperty=$apiProperty, apiDefault=$apiDefault, endpoints=$endpoints)"
}

/**
 * Server generation model of one endpoint.
 *
 * @property id endpoint ID used in diagnostics.
 * @property endpointAccess Kotlin expression reaching the endpoint value from the handler's API property.
 * @property handlerName allocated handler method name, unique within the handler interface.
 * @property summary endpoint documentation summary, if any.
 * @property method HTTP method.
 * @property pathTemplate path template using tapik's `{name}` and `{*name}` spelling.
 * @property responseName simple name of the shared response type.
 * @property body request body model, or `null` when the endpoint has no encoded request body.
 * @property acceptName local name for the raw `Accept` header, or `null` when no output carries a body.
 */
class ServerEndpointModel internal constructor(
    val id: String,
    val endpointAccess: String,
    val handlerName: String,
    val summary: String?,
    val method: Method,
    val pathTemplate: String,
    val responseName: String,
    paths: List<ServerWireParameter>,
    queries: List<ServerWireParameter>,
    headers: List<ServerWireParameter>,
    val body: ServerRequestBody?,
    handlerParameters: List<ServerParameter>,
    outputs: List<ServerOutput>,
    val acceptName: String?,
    reservedRawNames: Set<String>
) {
    /** Path variables in declaration order. */
    val paths: List<ServerWireParameter> = paths.snapshotList()

    /** Query parameters in declaration order. */
    val queries: List<ServerWireParameter> = queries.snapshotList()

    /** Request headers in declaration order. */
    val headers: List<ServerWireParameter> = headers.snapshotList()

    /** Handler parameters: required values first, then optional or defaulted values, each in declaration order. */
    val handlerParameters: List<ServerParameter> = handlerParameters.snapshotList()

    /** Outputs in declaration order. */
    val outputs: List<ServerOutput> = outputs.snapshotList()

    /** Local adapter names already allocated for this endpoint; targets allocate additional names around them. */
    val reservedRawNames: Set<String> = reservedRawNames.snapshotSet()

    override fun toString(): String = "ServerEndpointModel(id=$id, handlerName=$handlerName, method=$method)"
}

/**
 * One handler method parameter.
 *
 * @property name Kotlin parameter name.
 * @property type fully qualified Kotlin type.
 * @property defaultExpression default value expression, or `null` for a required parameter.
 */
class ServerParameter internal constructor(
    val name: String,
    val type: String,
    val defaultExpression: String? = null
) {
    override fun toString(): String = "ServerParameter(name=$name, type=$type, defaultExpression=$defaultExpression)"
}

/**
 * One path variable, query parameter, or request header read from the wire.
 *
 * @property name decoded local and handler parameter name.
 * @property rawName local name for the raw wire value.
 * @property wireName name on the wire.
 * @property type fully qualified decoded Kotlin type.
 * @property definitionAccess Kotlin expression reaching the parameter definition.
 * @property presence presence mode of the definition.
 * @property repeated whether the parameter is a repeated query parameter.
 * @property remaining whether the parameter is a terminal remaining path.
 */
class ServerWireParameter internal constructor(
    val name: String,
    val rawName: String,
    val wireName: String,
    val type: String,
    val definitionAccess: String,
    val presence: Presence<*>,
    val repeated: Boolean = false,
    val remaining: Boolean = false
) {
    override fun toString(): String = "ServerWireParameter(name=$name, wireName=$wireName, type=$type)"
}

/**
 * An encoded request body with one or more representations.
 *
 * @property name decoded local and handler parameter name.
 * @property rawName local name for the raw body bytes.
 * @property contentTypeName local name for the raw request `Content-Type`.
 * @property type fully qualified decoded Kotlin type shared by every representation.
 * @property optional whether `noBody` is also an alternative.
 */
class ServerRequestBody internal constructor(
    val name: String,
    val rawName: String,
    val contentTypeName: String,
    val type: String,
    alternatives: List<ServerBodyAlternative>,
    val optional: Boolean
) {
    /** Encoded representations in declaration order. */
    val alternatives: List<ServerBodyAlternative> = alternatives.snapshotList()

    override fun toString(): String = "ServerRequestBody(name=$name, type=$type, optional=$optional)"
}

/**
 * One encoded request body representation.
 *
 * @property definitionAccess Kotlin expression reaching the body definition.
 * @property mediaType normalized media type.
 */
class ServerBodyAlternative internal constructor(
    val definitionAccess: String,
    val mediaType: String
) {
    override fun toString(): String = "ServerBodyAlternative(mediaType=$mediaType)"
}

/**
 * One endpoint output and its shared response variant.
 *
 * @property variantName response variant name.
 * @property statusCode implied status code for exact matchers, or `null` when the handler supplies the status.
 * @property definitionAccess Kotlin expression reaching the output definition.
 * @property allowsNoBody whether `noBody` is an alternative.
 */
class ServerOutput internal constructor(
    val variantName: String,
    val statusCode: Int?,
    val definitionAccess: String,
    bodies: List<ServerOutputBody>,
    val allowsNoBody: Boolean,
    headers: List<ServerOutputHeader>
) {
    /** Encoded body representations in declaration order. */
    val bodies: List<ServerOutputBody> = bodies.snapshotList()

    /** Output headers in declaration order. */
    val headers: List<ServerOutputHeader> = headers.snapshotList()

    override fun toString(): String = "ServerOutput(variantName=$variantName, statusCode=$statusCode)"
}

/**
 * One encoded output body representation.
 *
 * @property type Kotlin source type of the encoded value.
 * @property definitionAccess Kotlin expression reaching the body definition.
 * @property mediaType normalized media type.
 */
class ServerOutputBody internal constructor(
    val type: KotlinSourceType,
    val definitionAccess: String,
    val mediaType: String
) {
    override fun toString(): String = "ServerOutputBody(mediaType=$mediaType)"
}

/**
 * One output header.
 *
 * @property name response field name, or `null` for a fixed header that is not a response field.
 * @property wireName name on the wire.
 * @property type Kotlin source type of the response field.
 * @property definitionAccess Kotlin expression reaching the header definition.
 * @property presence presence mode of the definition.
 * @property defaultExpression response field default expression, if any.
 */
class ServerOutputHeader internal constructor(
    val name: String?,
    val wireName: String,
    val type: KotlinSourceType,
    val definitionAccess: String,
    val presence: Presence<*>,
    val defaultExpression: String?
) {
    override fun toString(): String = "ServerOutputHeader(wireName=$wireName, presence=$presence)"
}
