package dev.akif.tapik.common.client

import dev.akif.tapik.Presence
import dev.akif.tapik.common.plugin.KotlinSourceType
import dev.akif.tapik.common.plugin.uniqueKotlinName

/**
 * Framework-free client generation model of one compiled API.
 *
 * Client targets render their client methods from this model. It holds Kotlin expressions that reach endpoint values,
 * never copies of endpoint definitions.
 *
 * @property apiType fully qualified Kotlin type of the API.
 * @property apiProperty client property name exposing the API value.
 * @property apiDefault Kotlin reference to the API `object` the API property defaults to, or `null` when the API
 * is created from a class and implementations supply it.
 */
class ClientApiModel internal constructor(
    val apiType: String,
    val apiProperty: String,
    val apiDefault: String?,
    endpoints: List<ClientEndpointModel>
) {
    /** Endpoint models in API declaration order. */
    val endpoints: List<ClientEndpointModel> = endpoints.snapshotList()

    override fun toString(): String =
        "ClientApiModel(apiType=$apiType, apiProperty=$apiProperty, apiDefault=$apiDefault, endpoints=$endpoints)"
}

/**
 * Client generation model of one endpoint.
 *
 * @property id endpoint ID used in diagnostics.
 * @property endpointAccess Kotlin expression reaching the endpoint value from the client's API property.
 * @property methodName allocated client method name, unique within the client interface.
 * @property summary endpoint documentation summary, if any.
 * @property responseName simple name of the shared response type.
 * @property body request body model, or `null` when the endpoint has no encoded request body.
 */
class ClientEndpointModel internal constructor(
    val id: String,
    val endpointAccess: String,
    val methodName: String,
    val summary: String?,
    val responseName: String,
    paths: List<ClientWireParameter>,
    queries: List<ClientWireParameter>,
    headers: List<ClientWireParameter>,
    val body: ClientRequestBody?,
    parameters: List<ClientParameter>,
    outputs: List<ClientOutput>
) {
    /** Path variables in declaration order. */
    val paths: List<ClientWireParameter> = paths.snapshotList()

    /** Query parameters in declaration order. */
    val queries: List<ClientWireParameter> = queries.snapshotList()

    /** Request headers in declaration order, including fixed headers. */
    val headers: List<ClientWireParameter> = headers.snapshotList()

    /** Method parameters: required values first, then optional or defaulted values, each in declaration order. */
    val parameters: List<ClientParameter> = parameters.snapshotList()

    /** Outputs in declaration order. */
    val outputs: List<ClientOutput> = outputs.snapshotList()

    /** Local declaration names of the generated method, clear of every parameter and response field name. */
    val localNames: ClientLocalNames =
        run {
            val used = this.parameters.mapTo(mutableSetOf(), ClientParameter::name)
            this.outputs.flatMapTo(used) { output -> output.headers.map(ClientOutputHeader::name) }
            ClientLocalNames(
                endpoint = uniqueKotlinName("endpoint", used),
                response = uniqueKotlinName("response", used),
                body = uniqueKotlinName("decodedBody", used),
                uriBuilder = uniqueKotlinName("uriBuilder", used)
            )
        }

    override fun toString(): String = "ClientEndpointModel(id=$id, methodName=$methodName)"
}

/**
 * One client method parameter.
 *
 * @property name Kotlin parameter name.
 * @property type fully qualified Kotlin type.
 * @property defaultExpression default value expression, or `null` for a required parameter.
 */
class ClientParameter internal constructor(
    val name: String,
    val type: String,
    val defaultExpression: String? = null
) {
    override fun toString(): String = "ClientParameter(name=$name, type=$type, defaultExpression=$defaultExpression)"
}

/**
 * One path variable, query parameter, or request header written to the wire.
 *
 * @property name method parameter name, or `null` for a fixed header that is not a parameter.
 * @property wireName name on the wire.
 * @property type fully qualified Kotlin type of the value before nullability; `List` for repeated queries and remaining
 * paths.
 * @property definitionAccess Kotlin expression reaching the parameter definition.
 * @property presence presence mode of the definition.
 * @property repeated whether the parameter is a repeated query parameter.
 * @property remaining whether the parameter is a terminal remaining path.
 */
class ClientWireParameter internal constructor(
    val name: String?,
    val wireName: String,
    val type: String,
    val definitionAccess: String,
    val presence: Presence<*>,
    val repeated: Boolean = false,
    val remaining: Boolean = false
) {
    override fun toString(): String = "ClientWireParameter(name=$name, wireName=$wireName, type=$type)"
}

/**
 * An encoded request body with one or more representations.
 *
 * @property name method parameter name.
 * @property valueType Kotlin source type encoded by every representation.
 * @property choiceTypeName shared request-body choice type name when several representations exist, otherwise `null`.
 * @property optional whether `noBody` is also an alternative.
 */
class ClientRequestBody internal constructor(
    val name: String,
    val valueType: KotlinSourceType,
    val choiceTypeName: String?,
    alternatives: List<ClientBodyAlternative>,
    val optional: Boolean
) {
    /** Encoded representations in declaration order. */
    val alternatives: List<ClientBodyAlternative> = alternatives.snapshotList()

    /** Method parameter type before nullability: the choice type, or the encoded value type. */
    val parameterType: String
        get() = choiceTypeName ?: valueType.source

    override fun toString(): String = "ClientRequestBody(name=$name, type=$parameterType, optional=$optional)"
}

/**
 * One encoded request body representation.
 *
 * @property variantName request-body choice variant name.
 * @property definitionAccess Kotlin expression reaching the body definition.
 */
class ClientBodyAlternative internal constructor(
    val variantName: String,
    val definitionAccess: String
) {
    override fun toString(): String = "ClientBodyAlternative(variantName=$variantName)"
}

/**
 * One endpoint output and its shared response variant.
 *
 * @property variantName response variant name.
 * @property definitionAccess Kotlin expression reaching the output definition from the method's endpoint local.
 * @property carriesStatus whether the response variant carries the received `Status`.
 * @property allowsNoBody whether `noBody` is an alternative.
 */
class ClientOutput internal constructor(
    val variantName: String,
    val definitionAccess: String,
    val carriesStatus: Boolean,
    bodies: List<ClientOutputBody>,
    val allowsNoBody: Boolean,
    headers: List<ClientOutputHeader>,
    fixedHeaders: List<ClientFixedOutputHeader>
) {
    /** Encoded body representations in declaration order. */
    val bodies: List<ClientOutputBody> = bodies.snapshotList()

    /** Response-field headers in declaration order. */
    val headers: List<ClientOutputHeader> = headers.snapshotList()

    /** Fixed headers in declaration order, which are response requirements rather than response fields. */
    val fixedHeaders: List<ClientFixedOutputHeader> = fixedHeaders.snapshotList()

    /** Whether a response-field or fixed header of this output is `Content-Type`, compared case-insensitively. */
    val declaresContentType: Boolean =
        (this.headers.map(ClientOutputHeader::wireName) + this.fixedHeaders.map(ClientFixedOutputHeader::wireName))
            .any { name -> name.equals("Content-Type", ignoreCase = true) }

    override fun toString(): String = "ClientOutput(variantName=$variantName, carriesStatus=$carriesStatus)"
}

/**
 * Local declaration names of one generated client method.
 *
 * Names are allocated after every method parameter and response field name of the endpoint, so an input named
 * `response` keeps its public name while the local moves aside.
 *
 * @property endpoint local holding the endpoint value.
 * @property response local holding the received response.
 * @property body local holding the decoded response body.
 * @property uriBuilder lambda parameter receiving a target's URI builder.
 */
class ClientLocalNames internal constructor(
    val endpoint: String,
    val response: String,
    val body: String,
    val uriBuilder: String
) {
    override fun toString(): String =
        "ClientLocalNames(endpoint=$endpoint, response=$response, body=$body, uriBuilder=$uriBuilder)"
}

/**
 * One encoded output body representation.
 *
 * @property type Kotlin source type of the decoded value.
 * @property definitionAccess Kotlin expression reaching the body definition from the method's endpoint local.
 */
class ClientOutputBody internal constructor(
    val type: KotlinSourceType,
    val definitionAccess: String
) {
    override fun toString(): String = "ClientOutputBody(definitionAccess=$definitionAccess)"
}

/**
 * One response-field output header.
 *
 * @property name response field name.
 * @property wireName name on the wire.
 * @property type Kotlin source type of the response field.
 * @property definitionAccess Kotlin expression reaching the header definition from the method's endpoint local.
 * @property presence presence mode of the definition.
 */
class ClientOutputHeader internal constructor(
    val name: String,
    val wireName: String,
    val type: KotlinSourceType,
    val definitionAccess: String,
    val presence: Presence<*>
) {
    override fun toString(): String = "ClientOutputHeader(wireName=$wireName, presence=$presence)"
}

/**
 * One fixed output header that a response must carry exactly.
 *
 * @property wireName name on the wire.
 * @property definitionAccess Kotlin expression reaching the header definition from the method's endpoint local.
 */
class ClientFixedOutputHeader internal constructor(
    val wireName: String,
    val definitionAccess: String
) {
    override fun toString(): String = "ClientFixedOutputHeader(wireName=$wireName)"
}
