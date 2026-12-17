package dev.akif.tapik.common.plugin

import java.util.Locale

/**
 * Returns the stable generated package for the API with JVM [apiBinaryName].
 *
 * The package is a base followed by the API's lowercased class name. The base is [packageName] when configured and the
 * API's own package otherwise, so `com.example.api.Books` generates into `com.example.api.books` by default and into
 * `com.example.generated.books` with package name `com.example.generated`. Each `$`-separated nesting segment of the
 * class name becomes one package segment. Segments are lowercased with [Locale.ROOT]. A class-name segment or API
 * package segment that is a Kotlin keyword is prefixed with `_`. This mapping is independent of API selection and of
 * whether the API comes from a compiled dependency or same-module sources, and it is part of generated-source
 * compatibility.
 *
 * @param packageName configured generated base package, or `null` to use the API's own package.
 * @param apiBinaryName fully qualified JVM binary name of the API type.
 * @return stable package for the API's generated declarations.
 * @throws IllegalArgumentException when [packageName] is invalid or [apiBinaryName] cannot form a Kotlin package.
 */
fun generatedApiPackage(
    packageName: String?,
    apiBinaryName: String
): String {
    require(packageName == null || packageName.split('.').all(String::isKotlinIdentifier)) {
        "Invalid generated package name '$packageName'"
    }
    require(apiBinaryName.split('.').all(String::isNotEmpty)) { "Invalid API binary name '$apiBinaryName'" }
    val apiPackage = apiBinaryName.substringBeforeLast('.', "")
    val base =
        packageName ?: apiPackage.split('.').filter(String::isNotEmpty).joinToString(".") { segment ->
            segment.underscoredWhenInvalid().also { escaped ->
                require(escaped.isKotlinIdentifier()) {
                    "API package '$apiPackage' of '$apiBinaryName' is not a valid Kotlin package; configure packageName"
                }
            }
        }
    val apiSegments =
        apiBinaryName.substringAfterLast('.').split('$').map { segment ->
            segment.lowercase(Locale.ROOT).underscoredWhenInvalid().also { escaped ->
                require(escaped.isKotlinIdentifier()) {
                    "API class '$apiBinaryName' cannot form a generated Kotlin package segment from '$segment'"
                }
            }
        }
    return (listOf(base).filter(String::isNotEmpty) + apiSegments).joinToString(".")
}

/**
 * Generated packages for the APIs of one target execution.
 *
 * @property packages one generated package per API, in request order.
 * @property warnings diagnostics for APIs that were separated from a package claimed by another execution.
 */
data class GeneratedApiPackages(
    val packages: List<String>,
    val warnings: List<String>
)

/**
 * Returns the [generatedApiPackage] of every API in [apiBinaryNames], in the same order.
 *
 * Within one execution, two APIs that map to the same package would generate the same endpoint types and target
 * declarations there, so such a request is rejected with the clashing declaration names. When an earlier execution has
 * claimed an API's package for a different API, as recorded in [claimedPackages], the API is separated into one extra
 * package segment derived from [targetId] by keeping its ASCII letters and digits, and a warning names both APIs and
 * packages. Executions for the same API keep sharing its package.
 *
 * @param packageName configured generated base package, or `null` to use each API's own package.
 * @param apiBinaryNames fully qualified JVM binary names of the selected APIs, in request order.
 * @param targetId ID of the generating target, such as `ktor-client`.
 * @param targetName human-readable target name used in diagnostics.
 * @param typeSuffix suffix of the target's main generated declaration, such as `Client`.
 * @param claimedPackages generated packages claimed by earlier executions, mapped to the binary name of their API.
 * @return one generated package per API, and warnings for separated APIs.
 * @throws IllegalArgumentException when an API is repeated, two APIs clash in one package, a separated package is also
 * claimed by a different API, or a name is invalid.
 */
fun generatedApiPackages(
    packageName: String?,
    apiBinaryNames: List<String>,
    targetId: String,
    targetName: String,
    typeSuffix: String,
    claimedPackages: Map<String, String> = emptyMap()
): GeneratedApiPackages {
    val targetSegment = targetId.filter { character -> character in 'a'..'z' || character in '0'..'9' }
    require(targetSegment.isKotlinIdentifier()) { "Generation target ID '$targetId' cannot form a package segment" }
    val owners = mutableMapOf<String, String>()
    val warnings = mutableListOf<String>()
    val packages =
        apiBinaryNames.map { apiBinaryName ->
            val basePackage = generatedApiPackage(packageName, apiBinaryName)
            val generatedPackage =
                when (val claimant = claimedPackages[basePackage]) {
                    null, apiBinaryName -> {
                        basePackage
                    }

                    else -> {
                        val separatedPackage = "$basePackage.$targetSegment"
                        val separatedClaimant = claimedPackages[separatedPackage]
                        require(separatedClaimant == null || separatedClaimant == apiBinaryName) {
                            "$targetName cannot generate API '$apiBinaryName': generated packages '$basePackage' " +
                                "and '$separatedPackage' are already used by APIs '$claimant' and " +
                                "'$separatedClaimant' in other executions; configure a different packageName"
                        }
                        warnings +=
                            "tapik $targetName: generated package '$basePackage' is already used by API " +
                            "'$claimant' in another execution, so API '$apiBinaryName' is generated into " +
                            "'$separatedPackage' instead; configure a different packageName to choose its " +
                            "package explicitly"
                        separatedPackage
                    }
                }
            val owner = owners.putIfAbsent(generatedPackage, apiBinaryName)
            require(owner != apiBinaryName) { "$targetName request repeats API class '$apiBinaryName'" }
            require(owner == null) {
                val typeName = apiBinaryName.substringAfterLast('.').substringAfterLast('$')
                "$targetName APIs '$owner' and '$apiBinaryName' would both generate ${typeName}Endpoints and " +
                    "$typeName$typeSuffix in package '$generatedPackage'; configure a different packageName or " +
                    "rename one API"
            }
            generatedPackage
        }
    return GeneratedApiPackages(packages, warnings)
}

/**
 * Returns the generated packages claimed by shared endpoint-types artifacts with [sharingKeys].
 *
 * Keys that do not identify endpoint types, including `null`, are ignored.
 *
 * @param sharingKeys sharing keys of artifacts generated by other executions.
 * @return generated package mapped to the binary name of the API that claims it.
 */
fun claimedApiPackages(sharingKeys: Iterable<String?>): Map<String, String> =
    sharingKeys
        .mapNotNull { key -> key?.removePrefix(ENDPOINT_TYPES_SHARING_KEY_PREFIX)?.takeIf { it != key } }
        .associate { claim -> claim.substringBefore(':') to claim.substringAfter(':') }

internal fun endpointTypesSharingKey(
    packageName: String,
    apiBinaryName: String
): String = "$ENDPOINT_TYPES_SHARING_KEY_PREFIX$packageName:$apiBinaryName"

private fun String.underscoredWhenInvalid(): String = if (isNotEmpty() && !isKotlinIdentifier()) "_$this" else this

private const val ENDPOINT_TYPES_SHARING_KEY_PREFIX: String = "endpoint-types:"
