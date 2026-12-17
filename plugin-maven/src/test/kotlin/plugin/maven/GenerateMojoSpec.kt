package dev.akif.tapik.plugin.maven

import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.ArtifactWriter
import dev.akif.tapik.common.plugin.GeneratedArtifact
import dev.akif.tapik.common.plugin.GenerationResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.apache.maven.model.Build
import org.apache.maven.plugin.MojoExecution
import org.apache.maven.plugin.MojoExecutionException
import org.apache.maven.plugin.descriptor.MojoDescriptor
import org.apache.maven.plugin.descriptor.PluginDescriptor
import org.apache.maven.plugin.logging.SystemStreamLog
import org.apache.maven.project.MavenProject
import java.io.File
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.util.Collections
import java.util.Enumeration
import java.util.ServiceConfigurationError

class GenerateMojoSpec :
    FunSpec({
        test("report registry construction and linkage errors through Maven's exception chain") {
            listOf(
                ConstructionFailureApiRegistry::class.java.name to ServiceConfigurationError::class.java,
                MissingDependencyApiRegistry::class.java.name to NoClassDefFoundError::class.java
            ).forEach { (provider, errorType) ->
                val fixture =
                    GenerateMojoFixture("generate-sources", dependencies = listOf(apiProviderDirectory(provider)))
                val failure = shouldThrow<MojoExecutionException> { fixture.mojo.execute() }

                failure.message shouldContain "Failed to load API registries from the project classpath"
                (failure.cause is IllegalStateException) shouldBe true
                failure.cause!!.cause!!.javaClass shouldBe errorType
                Files.exists(fixture.output) shouldBe false
            }
        }

        test("generate-sources registers artifacts without compiling or synchronizing them") {
            val fixture = GenerateMojoFixture("generate-sources")
            fixture.mojo.execute()

            Files.exists(fixture.output.resolve(fixture.sourcePath)) shouldBe true
            fixture.project.compileSourceRoots.contains(fixture.output.toString()) shouldBe true
            fixture.project.resources
                .single()
                .includes
                .single() shouldBe fixture.descriptorPath
            Files.exists(fixture.classes) shouldBe false
            Files.exists(fixture.workspace.resolve("target/tapik-generated-classes")) shouldBe false
        }

        test("separate an API from a package another execution claimed for a different API and warn") {
            val fixture = GenerateMojoFixture("generate-sources")
            ArtifactWriter.write(
                GenerationResult(
                    listOf(
                        GeneratedArtifact(
                            relativePath = "other/AuthorsEndpoints.kt",
                            mediaType = "text/x-kotlin",
                            kind = ArtifactKind.SOURCE,
                            content = "",
                            sharingKey = "endpoint-types:dev.akif.tapik.test.fixtures.library.authors:com.other.Authors"
                        )
                    )
                ),
                fixture.output,
                owner = "other-execution"
            )

            fixture.mojo.execute()

            Files.exists(
                fixture.output.resolve("dev/akif/tapik/test/fixtures/library/authors/springwebmvc/AuthorsServer.kt")
            ) shouldBe true
            Files.exists(fixture.output.resolve(fixture.sourcePath)) shouldBe false
            fixture.warnings shouldContainExactly
                listOf(
                    "tapik Spring WebMVC: generated package 'dev.akif.tapik.test.fixtures.library.authors' is " +
                        "already used by API 'com.other.Authors' in another execution, so API " +
                        "'dev.akif.tapik.test.fixtures.library.Authors' is generated into " +
                        "'dev.akif.tapik.test.fixtures.library.authors.springwebmvc' instead; configure a different " +
                        "packageName to choose its package explicitly"
                )
        }

        test("process-classes compiles and synchronizes generated classes and resources") {
            val fixture = GenerateMojoFixture("process-classes")
            Files.createDirectories(fixture.classes)
            fixture.mojo.execute()

            Files.exists(fixture.classes.resolve(fixture.classPath)) shouldBe true
            Files.exists(fixture.classes.resolve(fixture.descriptorPath)) shouldBe true
            fixture.project.compileSourceRoots.contains(fixture.output.toString()) shouldBe true
        }

        test("reject unsupported and missing lifecycle phases before writing outputs") {
            listOf("process-sources", "compile", "test-compile", "package", "validate", null).forEach { phase ->
                val fixture = GenerateMojoFixture(phase)
                val failure = shouldThrow<MojoExecutionException> { fixture.mojo.execute() }
                failure.message shouldContain "generate-sources"
                failure.message shouldContain "process-classes"
                failure.message shouldContain (phase ?: "missing")
                Files.exists(fixture.output) shouldBe false
                Files.exists(fixture.classes) shouldBe false
            }
        }

        test("direct invocation reports missing main compilation before writing artifacts") {
            val fixture = GenerateMojoFixture(null, MojoExecution.Source.CLI)
            val failure = shouldThrow<MojoExecutionException> { fixture.mojo.execute() }
            failure.message shouldContain "Direct"
            failure.message shouldContain "does not run"
            failure.message shouldContain "compile"
            Files.exists(fixture.output) shouldBe false
        }

        test("direct execution uses late generation even when the selected execution has an early binding") {
            listOf(null, "generate-sources").forEach { phase ->
                val fixture = GenerateMojoFixture(phase, MojoExecution.Source.CLI)
                Files.createDirectories(fixture.classes)
                fixture.mojo.execute()

                Files.exists(fixture.classes.resolve(fixture.classPath)) shouldBe true
                Files.exists(fixture.classes.resolve(fixture.descriptorPath)) shouldBe true
                fixture.messages.first() shouldContain "does not run user compilation"
                fixture.messages.first() shouldContain "may be stale"
            }
        }

        test("direct generation without compiled APIs fails before touching existing output") {
            val output = Files.createTempDirectory("tapik-direct-no-apis-")
            val sentinel = Files.writeString(output.resolve("existing.txt"), "unchanged")
            val withoutRegistries =
                object : ClassLoader(GenerateMojoSpec::class.java.classLoader) {
                    override fun getResources(name: String): Enumeration<URL> =
                        if (name == "META-INF/services/dev.akif.tapik.ApiRegistry") {
                            Collections.emptyEnumeration()
                        } else {
                            super.getResources(name)
                        }
                }

            val failure =
                shouldThrow<IllegalArgumentException> {
                    MavenGenerator().generate(
                        classpath = emptyList(),
                        targetId = "openapi",
                        targetConfiguration = emptyMap(),
                        outputDirectory = output,
                        executionId = "direct-test",
                        parentClassLoader = withoutRegistries,
                        pluginVersion = System.getProperty("tapik.project.version") ?: "1.2.3",
                        projectTapikVersions = emptySet(),
                        mode = MavenGenerationMode.DIRECT
                    )
                }
            failure.message shouldContain "Direct"
            failure.message shouldContain "no APIs in compiled registries"
            failure.message shouldContain "does not run user compilation"
            Files.readString(sentinel) shouldBe "unchanged"
            Files.list(output).use { it.count() } shouldBe 1L
        }
    })

private class GenerateMojoFixture(
    phase: String?,
    source: MojoExecution.Source = MojoExecution.Source.LIFECYCLE,
    dependencies: List<Path> = emptyList()
) {
    val workspace = Files.createTempDirectory("tapik-mojo-lifecycle-").toAbsolutePath()
    val output = workspace.resolve("target/generated")
    val classes = workspace.resolve("target/classes")
    val messages = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    val sourcePath = "dev/akif/tapik/test/fixtures/library/authors/AuthorsServer.kt"
    val classPath = sourcePath.removeSuffix(".kt") + ".class"
    val descriptorPath =
        "META-INF/tapik/spring/webmvc/" +
            "dev.akif.tapik.test.fixtures.library.authors.AuthorsGeneratedController.properties"
    val project =
        object : MavenProject() {
            override fun getCompileClasspathElements(): List<String> =
                listOf(classes.toString()) + dependencies.map(Path::toString) +
                    System.getProperty("java.class.path").split(File.pathSeparator)

            override fun getRuntimeClasspathElements(): List<String> = compileClasspathElements
        }.apply {
            artifactId = "lifecycle-fixture"
            file = workspace.resolve("pom.xml").toFile()
            build =
                Build().apply {
                    directory = workspace.resolve("target").toString()
                    outputDirectory = classes.toString()
                }
            artifacts = emptySet()
        }
    val mojo =
        GenerateMojo().apply {
            log =
                object : SystemStreamLog() {
                    override fun info(content: CharSequence) {
                        messages.add(content.toString())
                    }

                    override fun warn(content: CharSequence) {
                        warnings.add(content.toString())
                    }
                }
            inject("project", project)
            inject(
                "mojoExecution",
                MojoExecution(
                    MojoDescriptor().apply {
                        pluginDescriptor =
                            PluginDescriptor().apply {
                                version = System.getProperty("tapik.project.version") ?: "1.2.3"
                            }
                    },
                    "lifecycle-test",
                    source
                ).apply { lifecyclePhase = phase }
            )
            inject("target", "spring-webmvc")
            inject("outputDirectory", output.toFile())
            inject("includeApis", setOf("Authors"))
        }
}

private fun GenerateMojo.inject(
    name: String,
    value: Any
) {
    GenerateMojo::class.java
        .getDeclaredField(name)
        .apply { isAccessible = true }
        .set(this, value)
}
