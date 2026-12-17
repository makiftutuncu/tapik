package dev.akif.tapik.target.spring.restclient

import dev.akif.tapik.common.client.requireDistinctClientName
import dev.akif.tapik.common.plugin.*

/**
 * Generates a Spring `RestClient` client interface and endpoint types for each compiled tapik API.
 *
 * The optional scalar `packageName` option sets the generated base package; without it, each API's own package is the
 * base. Generated files go to the base followed by the lowercased API name. When an earlier execution already claimed that
 * package for a different API, the API is generated into an extra `springrestclient` package segment and the result carries a
 * warning. The scalar `clientSuffix` option defaults to
 * `Client`.
 */
object RestClientTarget : GenerationTarget {
    override val id: String = "spring-restclient"

    /**
     * Generates one composable client interface for every API in [request].
     *
     * @param request selected APIs and host-neutral target configuration.
     * @return generated Kotlin source artifacts in API order.
     * @throws IllegalArgumentException when configuration or an API type is invalid.
     * @throws CompiledApiInspectionException when an endpoint's compiled Kotlin type cannot be read.
     */
    override fun generate(request: GenerationRequest): GenerationResult {
        val configuration = RestClientTargetConfiguration.from(request.configuration)
        val packages =
            generatedApiPackages(
                packageName = configuration.packageName,
                apiBinaryNames = request.apis.map { api -> api.javaClass.name },
                targetId = id,
                targetName = "Spring RestClient",
                typeSuffix = configuration.clientSuffix,
                claimedPackages = request.claimedPackages
            )
        val artifacts =
            request.apis.zip(packages.packages).flatMap { (api, packageName) ->
                val apiTypeName = api.javaClass.simpleName
                require(apiTypeName.isKotlinIdentifier()) {
                    "Spring RestClient generation requires a valid API type name, but was '$apiTypeName'"
                }
                val clientName = apiTypeName + configuration.clientSuffix
                val compiled = CompiledApiReader.read(api)
                val endpointTypes = endpointTypesArtifact(compiled, packageName)
                val clientPath = packageName.replace('.', '/') + "/" + clientName + ".kt"
                requireDistinctClientName(
                    compiled = compiled,
                    clientSuffix = configuration.clientSuffix,
                    clientName = clientName,
                    clientPath = clientPath,
                    endpointTypesPath = endpointTypes.relativePath,
                    targetName = "Spring RestClient"
                )
                listOf(
                    endpointTypes,
                    GeneratedArtifact(
                        relativePath = clientPath,
                        mediaType = "text/x-kotlin",
                        kind = ArtifactKind.SOURCE,
                        content =
                            RestClientGenerator(
                                packageName = packageName,
                                clientName = clientName
                            ).generate(compiled)
                    )
                )
            }
        return GenerationResult(artifacts, packages.warnings)
    }
}

private data class RestClientTargetConfiguration(
    val packageName: String?,
    val clientSuffix: String
) {
    companion object {
        fun from(configuration: TargetConfiguration): RestClientTargetConfiguration {
            val unknown = configuration.values.keys - SUPPORTED_CONFIGURATION
            require(unknown.isEmpty()) {
                "Unknown Spring RestClient target configuration: ${unknown.sorted().joinToString()}"
            }
            val packageName = configuration.scalar("packageName")
            require(packageName == null || packageName.split('.').all(String::isKotlinIdentifier)) {
                "Spring RestClient target 'packageName' must be a valid Kotlin package, but was '$packageName'"
            }
            val clientSuffix = configuration.scalar("clientSuffix") ?: DEFAULT_CLIENT_SUFFIX
            require(clientSuffix.isKotlinIdentifier()) {
                "Spring RestClient target 'clientSuffix' must be a valid Kotlin identifier, but was '$clientSuffix'"
            }
            return RestClientTargetConfiguration(packageName, clientSuffix)
        }
    }
}

private fun TargetConfiguration.scalar(name: String): String? =
    when (val value = this[name]) {
        null -> null
        is ScalarConfigurationValue -> value.value
        else -> throw IllegalArgumentException("Spring RestClient target '$name' must be a scalar value")
    }

private val SUPPORTED_CONFIGURATION: Set<String> = setOf("packageName", "clientSuffix")
private const val DEFAULT_CLIENT_SUFFIX: String = "Client"
