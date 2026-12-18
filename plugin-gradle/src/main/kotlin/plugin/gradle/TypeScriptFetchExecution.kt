package dev.akif.tapik.plugin.gradle

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.OutputDirectory
import java.io.File
import javax.inject.Inject

/**
 * Typed configuration for one TypeScript fetch generation execution.
 *
 * Its TypeScript sources belong to a frontend build rather than this Gradle project, so they are written to
 * [outputDirectory] instead of the task's output root. The directory must be dedicated to generated code: Gradle
 * tracks it as a task output and restores it from the build cache as a whole.
 *
 * @param name unique execution name in the Gradle project.
 */
abstract class TypeScriptFetchExecution
    @Inject
    constructor(
        name: String
    ) : TapikExecution(name, "typescript-fetch") {
        /** Directory receiving the generated TypeScript sources, usually inside a frontend project. */
        @get:OutputDirectory
        abstract val outputDirectory: DirectoryProperty

        /** Sets the [outputDirectory]. */
        fun outputDirectory(directory: File) = outputDirectory.set(directory)

        override fun externalOutputDirectory(): File? = outputDirectory.orNull?.asFile

        override fun validateConfiguration() {
            super.validateConfiguration()
            require(outputDirectory.isPresent) { "tapik execution '$name' requires an outputDirectory" }
        }
    }
