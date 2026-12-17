package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.common.plugin.*

/**
 * Generates a suspending handler interface, a Ktor route-installation function, and shared endpoint types for each
 * compiled tapik API.
 *
 * The optional scalar `packageName` option sets the generated base package; without it, each API's own package is the
 * base. Generated files go to the base followed by the lowercased API name. When an earlier execution already claimed that
 * package for a different API, the API is generated into an extra `ktorserver` package segment and the result carries a
 * warning. `serverSuffix` defaults to `Server`, and
 * `routesSuffix` defaults to `Routes`.
 */
object KtorServerTarget : GenerationTarget {
    override val id: String = "ktor-server"

    override fun generate(request: GenerationRequest): GenerationResult {
        val configuration = KtorServerTargetConfiguration.from(request.configuration)
        val packages =
            generatedApiPackages(
                packageName = configuration.packageName,
                apiBinaryNames = request.apis.map { api -> api.javaClass.name },
                targetId = id,
                targetName = "Ktor server",
                typeSuffix = configuration.serverSuffix,
                claimedPackages = request.claimedPackages
            )
        return GenerationResult(
            request.apis.zip(packages.packages).flatMap { (api, packageName) ->
                val apiTypeName = api.javaClass.simpleName
                require(apiTypeName.isKotlinIdentifier()) {
                    "Ktor server generation requires a valid API type name, but was '$apiTypeName'"
                }
                val serverName = apiTypeName + configuration.serverSuffix
                val routesName = apiTypeName.replaceFirstChar(Char::lowercaseChar) + configuration.routesSuffix
                val compiled = CompiledApiReader.read(api)
                val endpointTypes = endpointTypesArtifact(compiled, packageName)
                val serverPath = packageName.replace('.', '/') + "/$serverName.kt"
                val suffix = configuration.serverSuffix
                require(!serverPath.equals(endpointTypes.relativePath, ignoreCase = true)) {
                    "Ktor server target 'serverSuffix' $suffix gives $serverName the source path of the shared " +
                        "endpoint types"
                }
                require(
                    endpointTypeNames(compiled).none { names ->
                        serverName == names.response ||
                            serverName == names.requestBody
                    }
                ) {
                    "Ktor server target 'serverSuffix' $suffix gives $serverName the name of a shared endpoint type"
                }
                listOf(
                    endpointTypes,
                    GeneratedArtifact(
                        relativePath = serverPath,
                        mediaType = "text/x-kotlin",
                        kind = ArtifactKind.SOURCE,
                        content = KtorServerGenerator(packageName, serverName, routesName).generate(compiled)
                    )
                )
            },
            packages.warnings
        )
    }
}

private data class KtorServerTargetConfiguration(
    val packageName: String?,
    val serverSuffix: String,
    val routesSuffix: String
) {
    companion object {
        fun from(configuration: TargetConfiguration): KtorServerTargetConfiguration {
            val unknown = configuration.values.keys - SUPPORTED_CONFIGURATION
            require(unknown.isEmpty()) {
                "Unknown Ktor server target configuration: ${unknown.sorted().joinToString()}"
            }
            val packageName = configuration.scalar("packageName")
            require(packageName == null || packageName.split('.').all(String::isKotlinIdentifier)) {
                "Ktor server target 'packageName' must be a valid Kotlin package, but was '$packageName'"
            }
            val serverSuffix = configuration.identifier("serverSuffix") ?: DEFAULT_SERVER_SUFFIX
            val routesSuffix = configuration.identifier("routesSuffix") ?: DEFAULT_ROUTES_SUFFIX
            return KtorServerTargetConfiguration(packageName, serverSuffix, routesSuffix)
        }
    }
}

private fun TargetConfiguration.identifier(name: String): String? =
    scalar(name)?.also { value ->
        require(value.isKotlinIdentifier()) {
            "Ktor server target '$name' must be a valid Kotlin identifier, but was '$value'"
        }
    }

private fun TargetConfiguration.scalar(name: String): String? =
    when (val value = this[name]) {
        null -> null
        is ScalarConfigurationValue -> value.value
        else -> throw IllegalArgumentException("Ktor server target '$name' must be a scalar value")
    }

private val SUPPORTED_CONFIGURATION: Set<String> = setOf("packageName", "serverSuffix", "routesSuffix")
private const val DEFAULT_SERVER_SUFFIX: String = "Server"
private const val DEFAULT_ROUTES_SUFFIX: String = "Routes"
