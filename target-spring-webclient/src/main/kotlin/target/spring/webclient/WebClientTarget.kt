package dev.akif.tapik.target.spring.webclient

import dev.akif.tapik.common.client.requireDistinctClientName
import dev.akif.tapik.common.plugin.*

/**
 * Generates a Spring `WebClient` client interface and endpoint types for each compiled tapik API.
 *
 * The optional scalar `packageName` option sets the generated base package; without it, each API's own package is the
 * base. Generated files go to the base followed by the lowercased API name. When an earlier execution already claimed
 * that package for a different API, the API is generated into an extra `springwebclient` package segment and the result
 * carries a warning. The scalar `clientSuffix` option defaults to `Client`. The scalar boolean `coroutines` option
 * defaults to `true`, generating `suspend` methods; `false` generates methods returning `Mono`.
 */
object WebClientTarget : GenerationTarget {
    override val id: String = "spring-webclient"

    /**
     * Generates one composable client interface for every API in [request].
     *
     * @param request selected APIs and host-neutral target configuration.
     * @return generated Kotlin source artifacts in API order.
     * @throws IllegalArgumentException when configuration or an API type is invalid.
     * @throws CompiledApiInspectionException when an endpoint's compiled Kotlin type cannot be read.
     */
    override fun generate(request: GenerationRequest): GenerationResult {
        val configuration = WebClientTargetConfiguration.from(request.configuration)
        val packages =
            generatedApiPackages(
                packageName = configuration.packageName,
                apiBinaryNames = request.apis.map { api -> api.javaClass.name },
                targetId = id,
                targetName = TARGET_NAME,
                typeSuffix = configuration.clientSuffix,
                claimedPackages = request.claimedPackages
            )
        val artifacts =
            request.apis.zip(packages.packages).flatMap { (api, packageName) ->
                val apiTypeName = api.javaClass.simpleName
                require(apiTypeName.isKotlinIdentifier()) {
                    "$TARGET_NAME generation requires a valid API type name, but was '$apiTypeName'"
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
                    targetName = TARGET_NAME
                )
                listOf(
                    endpointTypes,
                    GeneratedArtifact(
                        relativePath = clientPath,
                        mediaType = "text/x-kotlin",
                        kind = ArtifactKind.SOURCE,
                        content =
                            WebClientGenerator(
                                packageName = packageName,
                                clientName = clientName,
                                coroutines = configuration.coroutines
                            ).generate(compiled)
                    )
                )
            }
        return GenerationResult(artifacts, packages.warnings)
    }
}

private data class WebClientTargetConfiguration(
    val packageName: String?,
    val clientSuffix: String,
    val coroutines: Boolean
) {
    companion object {
        fun from(configuration: TargetConfiguration): WebClientTargetConfiguration {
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
            val coroutines =
                when (val value = configuration.scalar("coroutines")) {
                    null, "true" -> true
                    "false" -> false
                    else ->
                        throw IllegalArgumentException(
                            "$TARGET_NAME target 'coroutines' must be true or false, but was '$value'"
                        )
                }
            return WebClientTargetConfiguration(packageName, clientSuffix, coroutines)
        }
    }
}

private fun TargetConfiguration.scalar(name: String): String? =
    when (val value = this[name]) {
        null -> null
        is ScalarConfigurationValue -> value.value
        else -> throw IllegalArgumentException("$TARGET_NAME target '$name' must be a scalar value")
    }

private const val TARGET_NAME: String = "Spring WebClient"
private val SUPPORTED_CONFIGURATION: Set<String> = setOf("packageName", "clientSuffix", "coroutines")
private const val DEFAULT_CLIENT_SUFFIX: String = "Client"
