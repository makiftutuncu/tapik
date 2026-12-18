package dev.akif.tapik.plugin.gradle

import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Usage
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Delete
import org.jetbrains.kotlin.gradle.plugin.FilesSubpluginOption
import org.jetbrains.kotlin.gradle.plugin.InternalSubpluginOption
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerPluginSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.SubpluginArtifact
import org.jetbrains.kotlin.gradle.plugin.SubpluginOption

/**
 * Entry point for tapik's Kotlin/JVM Gradle integration.
 *
 * Applying the plugin attaches the tapik compiler plugin, creates the `tapik` extension, adds the
 * `tapikApiDependency` and `tapikTarget` dependency scopes, and registers the single `tapikGenerate` task. It does not
 * apply Kotlin/JVM or run generation merely because the plugin is present.
 */
class TapikGradlePlugin : KotlinCompilerPluginSupportPlugin {
    /** Applies tapik to [target]. */
    override fun apply(target: Project) {
        val apiDependency = target.declarableConfiguration("tapikApiDependency")
        val apiDependencyClasspath =
            target.runtimeClasspathConfiguration("tapikApiDependencyClasspath", apiDependency)
        val generationTargets = target.declarableConfiguration("tapikTarget")
        val targetClasspath = target.runtimeClasspathConfiguration("tapikTargetClasspath", generationTargets)
        listOf(
            "openapi",
            "spring-restclient",
            "spring-webclient",
            "spring-webmvc",
            "spring-webflux",
            "ktor-server",
            "ktor-client",
            "java-httpclient",
            "typescript-fetch"
        ).forEach { targetName ->
            generationTargets.dependencies.add(
                target.dependencies.create("dev.akif:tapik-target-$targetName:$tapikVersion")
            )
        }

        val extension =
            target.extensions.create(
                "tapik",
                TapikExtension::class.java,
                target.objects
            )
        extension.outputRoot.convention(target.layout.buildDirectory.dir("generated/tapik"))
        val emptyClasspath = target.files()
        val generation =
            target.tasks.register("tapikGenerate", TapikGenerateTask::class.java) { task ->
                task.group = "tapik"
                task.description = "Generates artifacts from tapik APIs"
                task.mode.set(extension.mode)
                task.pluginVersion.set(tapikVersion)
                task.tapikDependencyVersions.putAll(
                    targetClasspath.tapikDependencyVersions("tapikTargetClasspath")
                )
                task.tapikDependencyVersions.putAll(
                    extension.mode
                        .flatMap { selected ->
                            if (selected == Mode.COMPILED_API_DEPENDENCY) {
                                apiDependencyClasspath.tapikDependencyVersions("tapikApiDependencyClasspath")
                            } else {
                                target.providers.provider { emptyMap() }
                            }
                        }.orElse(target.providers.provider { emptyMap() })
                )
                task.executions.set(extension.orderedExecutions)
                task.apiDependencyClasspath.from(
                    extension.classpathForMode(Mode.COMPILED_API_DEPENDENCY, apiDependencyClasspath, emptyClasspath)
                )
                task.targetClasspath.from(targetClasspath)
                task.outputRoot.set(extension.outputRoot)
                task.projectDirectory.set(target.layout.projectDirectory)
            }
        target.configureTapikEnvironment(generation)
        target.wireCompiledApiDependencyOutputs(extension, generation)
        target.wireSameProjectGeneration(extension, generation)
    }

    /** Returns whether the tapik compiler plugin supports [kotlinCompilation]. */
    override fun isApplicable(kotlinCompilation: KotlinCompilation<*>): Boolean =
        kotlinCompilation.platformType == KotlinPlatformType.jvm

    /** Attaches tapik and its host-managed registry synchronization to [kotlinCompilation]. */
    override fun applyToCompilation(kotlinCompilation: KotlinCompilation<*>): Provider<List<SubpluginOption>> {
        val project = kotlinCompilation.target.project
        val registryIndex =
            project.layout.projectDirectory.file(
                compilerRegistryIndexPath(
                    targetIdentity = kotlinCompilation.target.name,
                    compilationIdentity = kotlinCompilation.name
                )
            )
        val registrySnapshotDirectory =
            project.layout.buildDirectory.dir(
                compilerRegistrySnapshotDirectoryPath(
                    targetIdentity = kotlinCompilation.target.name,
                    compilationIdentity = kotlinCompilation.name
                )
            )
        val registrySnapshot = registrySnapshotDirectory.map { directory -> directory.file("registry.index") }
        kotlinCompilation.compileTaskProvider.configure { task ->
            task.localState.register(registryIndex)
            task.outputs.dir(registrySnapshotDirectory).withPropertyName("tapikRegistrySnapshot")
        }
        project.tasks.named("clean", Delete::class.java).configure { task ->
            task.delete(registryIndex)
        }
        return project.provider {
            buildList {
                add(SubpluginOption(key = "incrementalRegistry", value = "true"))
                add(InternalSubpluginOption(key = "registryIndex", value = registryIndex.asFile.absolutePath))
                add(
                    InternalSubpluginOption(
                        key = "registrySnapshot",
                        value = registrySnapshot.get().asFile.absolutePath
                    )
                )
                kotlinCompilation.allKotlinSourceSets
                    .flatMap { sourceSet -> sourceSet.kotlin.srcDirs }
                    .map { directory -> directory.absoluteFile.normalize() }
                    .distinct()
                    .forEach { directory ->
                        add(
                            FilesSubpluginOption(
                                key = "sourceRoot",
                                files = listOf(directory)
                            )
                        )
                    }
            }
        }
    }

    /** Kotlin compiler plugin ID used by tapik. */
    override fun getCompilerPluginId(): String = "dev.akif.tapik"

    /** Compiler plugin artifact matching this Gradle plugin's version. */
    override fun getPluginArtifact(): SubpluginArtifact =
        SubpluginArtifact(
            groupId = "dev.akif",
            artifactId = "tapik-plugin-compiler",
            version = tapikVersion
        )
}

private fun Project.declarableConfiguration(name: String): Configuration =
    configurations.create(name) { configuration ->
        configuration.isCanBeDeclared = true
        configuration.isCanBeResolved = false
        configuration.isCanBeConsumed = false
        configuration.description = "Dependencies declared for tapik ${name.removePrefix("tapik").lowercase()}"
    }

private fun Project.runtimeClasspathConfiguration(
    name: String,
    dependencies: Configuration
): Configuration =
    configurations.create(name) { configuration ->
        configuration.isCanBeDeclared = false
        configuration.isCanBeResolved = true
        configuration.isCanBeConsumed = false
        configuration.extendsFrom(dependencies)
        configuration.attributes.attribute(
            Usage.USAGE_ATTRIBUTE,
            objects.named(Usage::class.java, Usage.JAVA_RUNTIME)
        )
    }
