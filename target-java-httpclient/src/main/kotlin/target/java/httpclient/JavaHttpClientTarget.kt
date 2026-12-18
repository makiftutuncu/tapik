package dev.akif.tapik.target.java.httpclient

import dev.akif.tapik.Body
import dev.akif.tapik.BodyInput
import dev.akif.tapik.Method
import dev.akif.tapik.common.client.requireDistinctClientName
import dev.akif.tapik.common.plugin.*
import dev.akif.tapik.id

/**
 * Generates a blocking JDK `HttpClient` client interface and shared endpoint types for each compiled tapik API.
 *
 * The optional scalar `packageName` option sets the generated base package; without it, each API's own package is the
 * base. Generated files go to the base followed by the lowercased API name. When an earlier execution already claimed that
 * package for a different API, the API is generated into an extra `javahttpclient` package segment and the result carries a
 * warning. `clientSuffix` defaults to `Client`.
 */
object JavaHttpClientTarget : GenerationTarget {
    override val id: String = "java-httpclient"

    /**
     * Generates one composable client interface for every API in [request].
     *
     * @param request selected APIs and host-neutral target configuration.
     * @return generated Kotlin source artifacts in API order.
     * @throws IllegalArgumentException when configuration, an API type, or an endpoint shape is unsupported.
     * @throws CompiledApiInspectionException when an endpoint's compiled Kotlin type cannot be read.
     */
    override fun generate(request: GenerationRequest): GenerationResult {
        val configuration = JavaHttpClientTargetConfiguration.from(request.configuration)
        val packages =
            generatedApiPackages(
                packageName = configuration.packageName,
                apiBinaryNames = request.apis.map { api -> api.javaClass.name },
                targetId = id,
                targetName = TARGET_NAME,
                typeSuffix = configuration.clientSuffix,
                claimedPackages = request.claimedPackages
            )
        return GenerationResult(
            request.apis.zip(packages.packages).flatMap { (api, packageName) ->
                val apiTypeName = api.javaClass.simpleName
                require(apiTypeName.isKotlinIdentifier()) {
                    "$TARGET_NAME generation requires a valid API type name, but was '$apiTypeName'"
                }
                val clientName = apiTypeName + configuration.clientSuffix
                val compiled = CompiledApiReader.read(api)
                compiled.endpoints.forEach(::validateJavaHttpClientRequest)
                val endpointTypes = endpointTypesArtifact(compiled, packageName)
                val clientPath = packageName.replace('.', '/') + "/$clientName.kt"
                requireDistinctClientName(
                    compiled = compiled,
                    clientSuffix = configuration.clientSuffix,
                    clientName = clientName,
                    clientPath = clientPath,
                    endpointTypesPath = endpointTypes.relativePath,
                    targetName = TARGET_NAME
                )
                listOf(
                    endpointTypes,
                    GeneratedArtifact(
                        relativePath = clientPath,
                        mediaType = "text/x-kotlin",
                        kind = ArtifactKind.SOURCE,
                        content = JavaHttpClientGenerator(packageName, clientName).generate(compiled)
                    )
                )
            },
            packages.warnings
        )
    }
}

private fun validateJavaHttpClientRequest(endpoint: CompiledEndpoint) {
    val value = endpoint.value
    require(value.method != Method.CONNECT) { "${value.id} uses CONNECT, which $TARGET_NAME cannot send" }
    val hasBody = (value.input as? BodyInput<*>)?.bodies?.values?.any { body -> body is Body<*> } == true
    value.headers.values.forEach { header ->
        RESTRICTED_REQUEST_HEADERS
            .firstOrNull { restricted ->
                restricted.equals(header.name, ignoreCase = true)
            }?.let {
                throw IllegalArgumentException("${value.id} declares request header $it, which $TARGET_NAME manages")
            }
        require(!hasBody || !header.name.equals("Content-Type", ignoreCase = true)) {
            "${value.id} declares request header Content-Type, which is derived from its request body representation"
        }
    }
}

private data class JavaHttpClientTargetConfiguration(
    val packageName: String?,
    val clientSuffix: String
) {
    companion object {
        fun from(configuration: TargetConfiguration): JavaHttpClientTargetConfiguration {
            val unknown = configuration.values.keys - SUPPORTED_CONFIGURATION
            require(unknown.isEmpty()) {
                "Unknown $TARGET_NAME target configuration: ${unknown.sorted().joinToString()}"
            }
            val packageName = configuration.scalar("packageName")
            require(packageName == null || packageName.split('.').all(String::isKotlinIdentifier)) {
                "$TARGET_NAME target 'packageName' must be a valid Kotlin package, but was '$packageName'"
            }
            val clientSuffix = configuration.scalar("clientSuffix") ?: DEFAULT_CLIENT_SUFFIX
            require(clientSuffix.isKotlinIdentifier()) {
                "$TARGET_NAME target 'clientSuffix' must be a valid Kotlin identifier, but was '$clientSuffix'"
            }
            return JavaHttpClientTargetConfiguration(packageName, clientSuffix)
        }
    }
}

private fun TargetConfiguration.scalar(name: String): String? =
    when (val value = this[name]) {
        null -> null
        is ScalarConfigurationValue -> value.value
        else -> throw IllegalArgumentException("$TARGET_NAME target '$name' must be a scalar value")
    }

private const val TARGET_NAME: String = "Java HttpClient"
private val RESTRICTED_REQUEST_HEADERS: List<String> =
    listOf("Connection", "Content-Length", "Expect", "Host", "Upgrade")
private val SUPPORTED_CONFIGURATION: Set<String> = setOf("packageName", "clientSuffix")
private const val DEFAULT_CLIENT_SUFFIX: String = "Client"
