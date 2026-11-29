package dev.akif.tapik.plugin.gradle

import org.gradle.api.Project
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.language.jvm.tasks.ProcessResources
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

internal fun Project.wireSameProjectGeneration(
    extension: TapikExtension,
    generation: TaskProvider<TapikGenerateTask>
) {
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        val main = extensions.getByType(SourceSetContainer::class.java).named("main").get()
        val processedResources =
            tasks.named(main.processResourcesTaskName, ProcessResources::class.java).map { task ->
                task.destinationDir
            }
        val compileDependencies = configurations.named(main.compileClasspathConfigurationName)
        val runtimeDependencies = configurations.named(main.runtimeClasspathConfigurationName)
        val sameProjectClasspath =
            objects.fileCollection().from(
                main.output.classesDirs,
                processedResources,
                compileDependencies,
                runtimeDependencies
            )
        val emptyClasspath = files()
        val sameProjectGeneration =
            extension.mode
                .map<List<Any>> { selected ->
                    if (selected == Mode.SAME_PROJECT) listOf(generation) else emptyList()
                }.orElse(emptyList())

        generation.configure { task ->
            task.apiDependencyClasspath.from(
                extension.classpathForMode(Mode.SAME_PROJECT, sameProjectClasspath, emptyClasspath)
            )
            task.tapikDependencyVersions.putAll(
                extension.mode
                    .flatMap { selected ->
                        if (selected == Mode.SAME_PROJECT) {
                            compileDependencies.get().tapikDependencyVersions("mainCompileClasspath")
                        } else {
                            providers.provider { emptyMap() }
                        }
                    }.orElse(providers.provider { emptyMap() })
            )
            task.tapikDependencyVersions.putAll(
                extension.mode
                    .flatMap { selected ->
                        if (selected == Mode.SAME_PROJECT) {
                            runtimeDependencies.get().tapikDependencyVersions("mainRuntimeClasspath")
                        } else {
                            providers.provider { emptyMap() }
                        }
                    }.orElse(providers.provider { emptyMap() })
            )
        }

        val unusedRoot = layout.buildDirectory.dir("tapik/unwired-main")
        val generatedSources =
            extension.directoryForMode(Mode.SAME_PROJECT, generation, unusedRoot, "sources")
        val generatedResources =
            extension.outputDirectoryForMode(Mode.SAME_PROJECT, unusedRoot, "resources")
        val kotlin = extensions.getByType(KotlinJvmProjectExtension::class.java)
        val mainCompilation = kotlin.target.compilations.getByName(KotlinCompilation.MAIN_COMPILATION_NAME)
        val generatedModuleName = "${project.name}_tapik_generated"
        val generatedCompilation =
            kotlin.target.compilations.create("tapikGenerated") { compilation ->
                compilation.defaultSourceSet.kotlin.setSrcDirs(listOf(generatedSources))
            }
        generatedCompilation.compileTaskProvider.configure { task ->
            (task as KotlinJvmCompile).apply {
                libraries.setFrom(
                    main.output.classesDirs,
                    processedResources,
                    compileDependencies,
                    runtimeDependencies
                )
                compilerOptions.moduleName.set(generatedModuleName)
            }
        }

        val sameProjectMode =
            extension.mode.map { selected -> selected == Mode.SAME_PROJECT }.orElse(false)
        mainCompilation.compileTaskProvider.configure { task ->
            task.doFirst { runningTask ->
                if (sameProjectMode.get()) {
                    runningTask.logger.lifecycle(
                        "tapik same-project generated declarations are unavailable to ordinary main source; " +
                            "move endpoint definitions to a separately compiled project and use Mode.COMPILED_API_DEPENDENCY"
                    )
                }
            }
        }
        val generatedClasses = layout.buildDirectory.dir("classes/kotlin/tapikGenerated")
        val sameProjectGeneratedCompilation =
            extension.mode
                .map<List<Any>> { selected ->
                    if (selected == Mode.SAME_PROJECT) listOf(generatedCompilation.compileTaskProvider) else emptyList()
                }.orElse(emptyList())
        main.output.dir(mapOf("builtBy" to sameProjectGeneratedCompilation), generatedClasses)
        main.output.dir(mapOf("builtBy" to sameProjectGeneration), generatedResources)
    }
}
