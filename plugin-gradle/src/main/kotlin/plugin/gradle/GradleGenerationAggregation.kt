package dev.akif.tapik.plugin.gradle

import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.GeneratedArtifact
import dev.akif.tapik.common.plugin.GenerationResult
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Path

internal data class GradleExecutionGeneration(
    val executionName: String,
    val result: GenerationResult,
    val externalOutputDirectory: Path? = null
)

/** Artifacts an execution writes to its own directory, outside the task's output root. */
internal data class GradleExternalGeneration(
    val executionName: String,
    val outputDirectory: Path,
    val result: GenerationResult
)

/**
 * Splits external artifacts from [results] after validating where they go.
 *
 * @param outputRoot task output root, which no external directory may share or nest with.
 * @return one external generation per execution that declares an external directory, in declaration order.
 * @throws IllegalStateException when an execution without an external directory returns external artifacts, or when
 * external directories overlap each other or the output root.
 */
internal fun externalGradleGenerations(
    results: List<GradleExecutionGeneration>,
    outputRoot: Path
): List<GradleExternalGeneration> {
    val root = outputRoot.toAbsolutePath().normalize()
    val externals =
        results.mapNotNull { generation ->
            val external = generation.result.artifacts.filter { artifact -> artifact.kind == ArtifactKind.EXTERNAL }
            val directory = generation.externalOutputDirectory?.toAbsolutePath()?.normalize()
            check(directory != null || external.isEmpty()) {
                "tapik execution '${generation.executionName}' generated external artifacts, but its execution type " +
                    "declares no output directory for them"
            }
            directory?.let { GradleExternalGeneration(generation.executionName, it, GenerationResult(external)) }
        }
    externals.forEach { external ->
        check(!external.outputDirectory.overlaps(root)) {
            "tapik execution '${external.executionName}' output directory ${external.outputDirectory} must be " +
                "outside the task output root $root"
        }
    }
    externals.forEachIndexed { index, external ->
        externals
            .drop(index + 1)
            .firstOrNull { other ->
                other.outputDirectory.overlaps(external.outputDirectory)
            }?.let { other ->
                error(
                    "tapik executions '${external.executionName}' and '${other.executionName}' " +
                        "must use separate output directories"
                )
            }
    }
    return externals
}

private fun Path.overlaps(other: Path): Boolean = startsWith(other) || other.startsWith(this)

internal fun aggregateGradleGenerationResults(results: List<GradleExecutionGeneration>): GenerationResult {
    val claims = linkedMapOf<String, GradleArtifactClaim>()
    results.forEach { generation ->
        generation.result.artifacts.filter { artifact -> artifact.kind != ArtifactKind.EXTERNAL }.forEach { artifact ->
            val routed = artifact.copy(relativePath = "${artifact.kind.directory}/${artifact.relativePath}")
            val existing = claims[routed.relativePath]
            if (existing == null) {
                claims[routed.relativePath] = GradleArtifactClaim(generation.executionName, routed)
            } else {
                check(existing.artifact.compatiblyShares(routed)) {
                    "tapik generated path '${routed.relativePath}' conflicts between executions " +
                        "'${existing.executionName}' and '${generation.executionName}'"
                }
            }
        }
    }
    return GenerationResult(claims.values.map(GradleArtifactClaim::artifact))
}

private data class GradleArtifactClaim(
    val executionName: String,
    val artifact: GeneratedArtifact
)

private val ArtifactKind.directory: String
    get() =
        when (this) {
            ArtifactKind.SOURCE -> "sources"
            ArtifactKind.RESOURCE -> "resources"
            ArtifactKind.DOCUMENTATION -> "documentation"
            ArtifactKind.EXTERNAL -> error("External artifacts are written to their execution's own directory")
        }

private fun GeneratedArtifact.compatiblyShares(other: GeneratedArtifact): Boolean =
    sharingKey != null &&
        sharingKey == other.sharingKey &&
        content.toByteArray(UTF_8).contentEquals(other.content.toByteArray(UTF_8))
