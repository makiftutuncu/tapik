package dev.akif.tapik.plugin.maven

import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.GenerationResult
import dev.akif.tapik.common.plugin.GenerationTarget
import dev.akif.tapik.common.plugin.GenerationTargetRegistry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.net.URLClassLoader
import java.nio.file.Files

private val tapikProjectVersion = System.getProperty("tapik.project.version") ?: "1.2.3"

class MavenTargetLoadingSpec :
    FunSpec({
        test("diagnose a target provider present only on the project classpath") {
            val projectDependency = targetProviderDirectory(ProjectOnlyTargetRegistry::class.java.name)

            val error =
                shouldThrow<IllegalArgumentException> {
                    generateWith(targetId = "project-only", classpath = listOf(projectDependency))
                }

            error.message shouldContain "Generation target 'project-only' was found on the project classpath"
            error.message shouldContain "plugin dependencies"
        }

        test("list plugin-visible targets when a target is unknown") {
            val error =
                shouldThrow<IllegalArgumentException> {
                    generateWith(targetId = "missing")
                }

            error.message shouldContain "Unknown generation target 'missing'"
            error.message shouldContain
                "Available targets: java-httpclient, ktor-client, ktor-server, openapi, spring-restclient, " +
                "spring-webclient, spring-webflux, spring-webmvc, typescript-fetch"
            error.message shouldContain "plugin dependencies"
        }

        test("diagnose broken target providers in the Maven plugin realm") {
            val brokenProvider = targetProviderDirectory("example.MissingTargetRegistry")
            val previous = Thread.currentThread().contextClassLoader
            URLClassLoader(
                arrayOf(brokenProvider.toUri().toURL()),
                MavenTargetLoadingSpec::class.java.classLoader
            ).use { pluginClassLoader ->
                val error =
                    shouldThrow<IllegalStateException> {
                        generateWith(targetId = "missing", parentClassLoader = pluginClassLoader)
                    }

                error.message shouldContain "Failed to load generation targets from the Maven plugin classpath"
                error.message shouldContain "compatible tapik versions"
            }
            Thread.currentThread().contextClassLoader shouldBe previous
        }
    })

private fun generateWith(
    targetId: String,
    classpath: List<java.nio.file.Path> = emptyList(),
    parentClassLoader: ClassLoader = MavenTargetLoadingSpec::class.java.classLoader
) {
    val output = Files.createTempDirectory("tapik-maven-target-").apply { toFile().deleteOnExit() }
    MavenGenerator().generate(
        classpath = testApiClasspath + classpath,
        targetId = targetId,
        targetConfiguration = emptyMap(),
        outputDirectory = output,
        executionId = "target-loading",
        parentClassLoader = parentClassLoader,
        pluginVersion = tapikProjectVersion,
        projectTapikVersions = setOf(tapikProjectVersion)
    )
}

private fun targetProviderDirectory(providerName: String): java.nio.file.Path {
    val directory = Files.createTempDirectory("tapik-target-provider-").apply { toFile().deleteOnExit() }
    val service =
        directory.resolve(
            "META-INF/services/dev.akif.tapik.common.plugin.GenerationTargetRegistry"
        )
    Files.createDirectories(service.parent)
    Files.writeString(service, "$providerName\n")
    return directory
}

class ProjectOnlyTargetRegistry : GenerationTargetRegistry {
    override val targets: List<GenerationTarget> =
        listOf(
            object : GenerationTarget {
                override val id: String = "project-only"

                override fun generate(request: GenerationRequest): GenerationResult = GenerationResult(emptyList())
            }
        )
}
