package dev.akif.tapik.target.spring.webflux

import dev.akif.tapik.common.plugin.*

/**
 * Generates a Spring WebFlux server interface, endpoint types, and a registration descriptor for each compiled tapik
 * API.
 *
 * The optional scalar `packageName` option sets the generated base package; without it, each API's own package is the
 * base. Generated files go to the base followed by the lowercased API name. When an earlier execution already claimed that
 * package for a different API, the API is generated into an extra `springwebflux` package segment and the result carries a
 * warning. `serverSuffix` defaults to `Server`, and `controllerSuffix` defaults to `GeneratedController`. The scalar
 * boolean `coroutines` option defaults to `true`, generating `suspend` handlers and mappings; `false` generates handlers
 * returning `Mono`.
 */
object WebFluxTarget : GenerationTarget {
    override val id: String = "spring-webflux"

    override fun generate(request: GenerationRequest): GenerationResult {
        val configuration = WebFluxTargetConfiguration.from(request.configuration)
        val packages =
            generatedApiPackages(
                packageName = configuration.packageName,
                apiBinaryNames = request.apis.map { api -> api.javaClass.name },
                targetId = id,
                targetName = "Spring WebFlux",
                typeSuffix = configuration.serverSuffix,
                claimedPackages = request.claimedPackages
            )
        return GenerationResult(
            request.apis.zip(packages.packages).flatMap { (api, packageName) ->
                val apiTypeName = api.javaClass.simpleName
                require(apiTypeName.isKotlinIdentifier()) {
                    "Spring WebFlux generation requires a valid API type name, but was '$apiTypeName'"
                }
                val serverName = apiTypeName + configuration.serverSuffix
                val controllerName = apiTypeName + configuration.controllerSuffix
                val serverType = "$packageName.$serverName"
                val controllerType = "$packageName.$controllerName"
                val compiled = CompiledApiReader.read(api)
                listOf(
                    endpointTypesArtifact(compiled, packageName),
                    GeneratedArtifact(
                        relativePath = packageName.replace('.', '/') + "/$serverName.kt",
                        mediaType = "text/x-kotlin",
                        kind = ArtifactKind.SOURCE,
                        content =
                            WebFluxGenerator(
                                packageName = packageName,
                                serverName = serverName,
                                controllerName = controllerName,
                                coroutines = configuration.coroutines
                            ).generate(compiled)
                    ),
                    GeneratedArtifact(
                        relativePath = "META-INF/tapik/spring/webflux/$controllerType.properties",
                        mediaType = "text/plain",
                        kind = ArtifactKind.RESOURCE,
                        content = "handler=$serverType\nadapter=$controllerType\n"
                    )
                )
            },
            packages.warnings
        )
    }
}

private data class WebFluxTargetConfiguration(
    val packageName: String?,
    val serverSuffix: String,
    val controllerSuffix: String,
    val coroutines: Boolean
) {
    companion object {
        fun from(configuration: TargetConfiguration): WebFluxTargetConfiguration {
            val unknown = configuration.values.keys - SUPPORTED_CONFIGURATION
            require(unknown.isEmpty()) {
                "Unknown Spring WebFlux target configuration: ${unknown.sorted().joinToString()}"
            }
            val packageName = configuration.scalar("packageName")
            require(packageName == null || packageName.split('.').all(String::isKotlinIdentifier)) {
                "Spring WebFlux target 'packageName' must be a valid Kotlin package, but was '$packageName'"
            }
            val serverSuffix = configuration.scalar("serverSuffix") ?: DEFAULT_SERVER_SUFFIX
            require(serverSuffix.isKotlinIdentifier()) {
                "Spring WebFlux target 'serverSuffix' must be a valid Kotlin identifier, but was '$serverSuffix'"
            }
            val controllerSuffix = configuration.scalar("controllerSuffix") ?: DEFAULT_CONTROLLER_SUFFIX
            require(controllerSuffix.isKotlinIdentifier()) {
                "Spring WebFlux target 'controllerSuffix' must be a valid Kotlin identifier, but was '$controllerSuffix'"
            }
            require(serverSuffix != controllerSuffix) {
                "Spring WebFlux target 'serverSuffix' and 'controllerSuffix' must differ"
            }
            val coroutines =
                when (val value = configuration.scalar("coroutines")) {
                    null, "true" -> true
                    "false" -> false
                    else ->
                        throw IllegalArgumentException(
                            "Spring WebFlux target 'coroutines' must be true or false, but was '$value'"
                        )
                }
            return WebFluxTargetConfiguration(packageName, serverSuffix, controllerSuffix, coroutines)
        }
    }
}

private fun TargetConfiguration.scalar(name: String): String? =
    when (val value = this[name]) {
        null -> null
        is ScalarConfigurationValue -> value.value
        else -> throw IllegalArgumentException("Spring WebFlux target '$name' must be a scalar value")
    }

private val SUPPORTED_CONFIGURATION: Set<String> =
    setOf("packageName", "serverSuffix", "controllerSuffix", "coroutines")
private const val DEFAULT_SERVER_SUFFIX: String = "Server"
private const val DEFAULT_CONTROLLER_SUFFIX: String = "GeneratedController"
