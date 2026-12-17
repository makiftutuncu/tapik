package dev.akif.tapik.plugin.gradle

import dev.akif.tapik.common.plugin.GeneratedArtifact
import dev.akif.tapik.common.plugin.GenerationResult
import dev.akif.tapik.common.plugin.claimedApiPackages
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import java.io.Serializable

internal interface GradleGenerationWorkParameters : WorkParameters {
    val apiDependencyClasspath: ConfigurableFileCollection
    val mode: Property<Mode>
    val executions: ListProperty<GradleGenerationWorkExecution>
    val resultDirectory: DirectoryProperty
}

internal abstract class GradleGenerationWorkAction : WorkAction<GradleGenerationWorkParameters> {
    final override fun execute() {
        val executions = parameters.executions.get()
        val session =
            try {
                GradleGenerationLoader.open(
                    apiDependencyClasspath = parameters.apiDependencyClasspath.files.map { file -> file.toPath() },
                    mode = parameters.mode.get(),
                    targetClassLoader = javaClass.classLoader
                )
            } catch (failure: Exception) {
                throw executions.first().failure(failure)
            }
        session.use {
            generateInDeclarationOrder(executions) { execution, claimedPackages ->
                try {
                    val result =
                        session.generate(
                            targetId = execution.targetId,
                            configuration = execution.configuration,
                            includeApis = execution.includeApis,
                            excludeApis = execution.excludeApis,
                            claimedPackages = claimedPackages
                        )
                    val resultFile =
                        parameters.resultDirectory
                            .file(execution.resultFileName)
                            .get()
                            .asFile
                            .toPath()
                    GradleGenerationResultCodec.write(resultFile, result)
                    result
                } catch (failure: Exception) {
                    throw execution.failure(failure)
                }
            }
        }
    }
}

/**
 * Generates [executions] in declaration order, passing each one the generated packages claimed by earlier executions.
 *
 * All executions of one task write to the same output root, so a later execution separates an API whose package an
 * earlier execution already claimed for a different API. The earliest claim of a package wins.
 */
internal fun <Execution> generateInDeclarationOrder(
    executions: List<Execution>,
    generate: (Execution, Map<String, String>) -> GenerationResult
): List<GenerationResult> {
    val claimedPackages = linkedMapOf<String, String>()
    return executions.map { execution ->
        generate(execution, LinkedHashMap(claimedPackages)).also { result ->
            claimedApiPackages(result.artifacts.map(GeneratedArtifact::sharingKey)).forEach { (packageName, api) ->
                claimedPackages.putIfAbsent(packageName, api)
            }
        }
    }
}

internal data class GradleGenerationWorkExecution(
    val executionName: String,
    val targetId: String,
    val configuration: Map<String, GradleConfigurationValue>,
    val includeApis: Set<String>,
    val excludeApis: Set<String>,
    val resultFileName: String
) : Serializable

private fun GradleGenerationWorkExecution.failure(cause: Exception): IllegalStateException =
    IllegalStateException(
        "tapik execution '$executionName' for target '$targetId' failed",
        cause
    )
