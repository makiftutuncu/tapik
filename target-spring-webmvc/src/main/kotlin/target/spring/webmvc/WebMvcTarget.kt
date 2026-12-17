package dev.akif.tapik.target.spring.webmvc

import dev.akif.tapik.common.plugin.*

/**
 * Generates a Spring WebMVC server interface, endpoint types, and a registration descriptor for each compiled tapik
 * API.
 *
 * The optional scalar `packageName` option sets the generated base package; without it, each API's own package is the
 * base. Generated files go to the base followed by the lowercased API name. When an earlier execution already claimed that
 * package for a different API, the API is generated into an extra `springwebmvc` package segment and the result carries a
 * warning. `serverSuffix` defaults to `Server`, and
 * `controllerSuffix` defaults to `GeneratedController`.
 */
object WebMvcTarget : GenerationTarget {
    override val id: String = "spring-webmvc"

    override fun generate(request: GenerationRequest): GenerationResult {
        val configuration = WebMvcTargetConfiguration.from(request.configuration)
        val packages =
            generatedApiPackages(
                packageName = configuration.packageName,
                apiBinaryNames = request.apis.map { api -> api.javaClass.name },
                targetId = id,
                targetName = "Spring WebMVC",
                typeSuffix = configuration.serverSuffix,
                claimedPackages = request.claimedPackages
            )
        return GenerationResult(
            request.apis.zip(packages.packages).flatMap { (api, packageName) ->
                val apiTypeName = api.javaClass.simpleName
                require(apiTypeName.isKotlinIdentifier()) {
                    "Spring WebMVC generation requires a valid API type name, but was '$apiTypeName'"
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
                            WebMvcGenerator(
                                packageName = packageName,
                                serverName = serverName,
                                controllerName = controllerName
                            ).generate(compiled)
                    ),
                    GeneratedArtifact(
                        relativePath = "META-INF/tapik/spring/webmvc/$controllerType.properties",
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

private data class WebMvcTargetConfiguration(
    val packageName: String?,
    val serverSuffix: String,
    val controllerSuffix: String
) {
    companion object {
        fun from(configuration: TargetConfiguration): WebMvcTargetConfiguration {
            val unknown = configuration.values.keys - SUPPORTED_CONFIGURATION
            require(unknown.isEmpty()) {
                "Unknown Spring WebMVC target configuration: ${unknown.sorted().joinToString()}"
            }
            val packageName = configuration.scalar("packageName")
            require(packageName == null || packageName.split('.').all(String::isKotlinIdentifier)) {
                "Spring WebMVC target 'packageName' must be a valid Kotlin package, but was '$packageName'"
            }
            val serverSuffix = configuration.scalar("serverSuffix") ?: DEFAULT_SERVER_SUFFIX
            require(serverSuffix.isKotlinIdentifier()) {
                "Spring WebMVC target 'serverSuffix' must be a valid Kotlin identifier, but was '$serverSuffix'"
            }
            val controllerSuffix = configuration.scalar("controllerSuffix") ?: DEFAULT_CONTROLLER_SUFFIX
            require(controllerSuffix.isKotlinIdentifier()) {
                "Spring WebMVC target 'controllerSuffix' must be a valid Kotlin identifier, but was '$controllerSuffix'"
            }
            require(serverSuffix != controllerSuffix) {
                "Spring WebMVC target 'serverSuffix' and 'controllerSuffix' must differ"
            }
            return WebMvcTargetConfiguration(packageName, serverSuffix, controllerSuffix)
        }
    }
}

private fun TargetConfiguration.scalar(name: String): String? =
    when (val value = this[name]) {
        null -> null
        is ScalarConfigurationValue -> value.value
        else -> throw IllegalArgumentException("Spring WebMVC target '$name' must be a scalar value")
    }

private val SUPPORTED_CONFIGURATION: Set<String> = setOf("packageName", "serverSuffix", "controllerSuffix")
private const val DEFAULT_SERVER_SUFFIX: String = "Server"
private const val DEFAULT_CONTROLLER_SUFFIX: String = "GeneratedController"
