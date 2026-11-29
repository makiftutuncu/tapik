package dev.akif.tapik.plugin.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.nio.file.Path

class GenerationFailureSpec :
    FunSpec({
        test("diagnose unknown targets empty API sets and empty selections") {
            val unknownTarget = generationProject()
            unknownTarget.writeBuild(
                """
                target('company', 'missing') {
                }
                """.trimIndent()
            )
            val unknown = unknownTarget.runAndFail("tapikGenerate")
            unknown.output shouldContain "tapik execution 'company' for target 'missing' failed"
            unknown.output shouldContain "Unknown generation target 'missing' on tapikTargetClasspath"
            unknown.output shouldContain "tapikTarget"

            val emptyApiProject = generationProject()
            emptyApiProject.writeBuild(
                tapikBlock =
                    """
                    openApi('docs') {
                        version('1.0.0')
                    }
                    """.trimIndent(),
                apiDependencies = ""
            )
            val empty = emptyApiProject.runAndFail("tapikGenerate")
            empty.output shouldContain "tapik execution 'docs' for target 'openapi' failed"
            empty.output shouldContain "No APIs were discovered on tapikApiDependencyClasspath"
            empty.output shouldContain "tapikApiDependency"

            val emptySelection = generationProject()
            emptySelection.writeBuild(
                """
                openApi('docs') {
                    excludeApis('Authors', 'Books', 'Catalog')
                    version('1.0.0')
                }
                """.trimIndent()
            )
            val selection = emptySelection.runAndFail("tapikGenerate")
            selection.output shouldContain "tapik execution 'docs' for target 'openapi' failed"
            selection.output shouldContain "API selection must retain at least one API"
        }

        test("diagnose incompatible tapik dependencies before isolated generation") {
            val project = generationProject()
            project.publishTapikModule("tapik-incompatible", "9.9.9")
            project.writeBuild(
                tapikBlock =
                    """
                    openApi('docs') {
                        version('1.0.0')
                    }
                    """.trimIndent(),
                additionalDependencies =
                    """
                    tapikApiDependency 'dev.akif:tapik-incompatible:9.9.9'
                    ${linkageFailingTargetDependency()}
                    """.trimIndent()
            )

            val failure = project.runAndFail("tapikGenerate")

            failure.output shouldContain
                "tapik Gradle plugin $gradleTestTapikVersion is incompatible with resolved dependencies"
            failure.output shouldContain "tapikApiDependencyClasspath contains dev.akif:tapik-incompatible:9.9.9"
            failure.output shouldContain "Align every dev.akif:tapik-* dependency with the plugin version"
        }

        test("diagnose incompatible tapik project dependencies before isolated generation") {
            val project = generationProject()
            project.includeTapikProject("tapik-incompatible", "9.9.9")
            project.writeBuild(
                tapikBlock =
                    """
                    openApi('docs') {
                        version('1.0.0')
                    }
                    """.trimIndent(),
                additionalDependencies =
                    """
                    tapikApiDependency project(':tapik-incompatible')
                    ${linkageFailingTargetDependency()}
                    """.trimIndent()
            )

            val failure = project.runAndFail("tapikGenerate")

            failure.output shouldContain
                "tapik Gradle plugin $gradleTestTapikVersion is incompatible with resolved dependencies"
            failure.output shouldContain "tapikApiDependencyClasspath"
            failure.output shouldContain "dev.akif:tapik-incompatible:9.9.9"
            failure.output shouldContain "project :tapik-incompatible"
            project.generatedFiles() shouldBe emptyList()
        }

        test("diagnose incompatible tapik components substituted by an included build") {
            val project = generationProject()
            project.includeSubstitutedTapikBuild("tapik-incompatible", "9.9.9")
            project.writeBuild(
                tapikBlock =
                    """
                    openApi('docs') {
                        version('1.0.0')
                    }
                    """.trimIndent(),
                additionalDependencies =
                    """
                    tapikApiDependency 'dev.akif:tapik-incompatible:$gradleTestTapikVersion'
                    ${linkageFailingTargetDependency()}
                    """.trimIndent()
            )

            val failure = project.runAndFail("tapikGenerate")

            failure.output shouldContain
                "tapik Gradle plugin $gradleTestTapikVersion is incompatible with resolved dependencies"
            failure.output shouldContain "tapikApiDependencyClasspath"
            failure.output shouldContain "dev.akif:tapik-incompatible:9.9.9"
            failure.output shouldContain "included build"
            failure.output shouldContain "tapik-incompatible"
            project.generatedFiles() shouldBe emptyList()
        }

        test("accept compatible tapik project and included-build components") {
            val project = generationProject()
            project.includeTapikProject("tapik-compatible", gradleTestTapikVersion)
            project.writeBuild(
                tapikBlock =
                    """
                    openApi('docs') {
                        version('1.0.0')
                    }
                    """.trimIndent(),
                additionalDependencies = "tapikApiDependency project(':tapik-compatible')"
            )

            project.run("tapikGenerate")
            project.generatedFiles().shouldNotBeEmpty()

            val composite = generationProject()
            composite.includeSubstitutedTapikBuild("tapik-compatible", gradleTestTapikVersion)
            composite.writeBuild(
                tapikBlock =
                    """
                    openApi('docs') {
                        version('1.0.0')
                    }
                    """.trimIndent(),
                additionalDependencies =
                    "tapikApiDependency 'dev.akif:tapik-compatible:$gradleTestTapikVersion'"
            )

            composite.run("tapikGenerate")
            composite.generatedFiles().shouldNotBeEmpty()
        }

        test("frame target exceptions with their execution and target") {
            val descriptorRoot = Files.createTempDirectory("tapik-gradle-throwing-target-")
            val descriptor =
                descriptorRoot.resolve("META-INF/services/dev.akif.tapik.common.plugin.GenerationTargetRegistry")
            Files.createDirectories(descriptor.parent)
            Files.writeString(descriptor, ThrowingTargetRegistry::class.qualifiedName + "\n")
            val testClasses =
                Path.of(
                    ThrowingTargetRegistry::class.java.protectionDomain.codeSource.location
                        .toURI()
                )
            val project = generationProject()
            project.writeBuild(
                tapikBlock =
                    """
                    target('explode', 'throwing') {
                    }
                    """.trimIndent(),
                additionalDependencies =
                    "tapikTarget files('${descriptorRoot.gradleGroovyPath()}', '${testClasses.gradleGroovyPath()}')"
            )

            val failure = project.runAndFail("tapikGenerate")

            failure.output shouldContain "tapik execution 'explode' for target 'throwing' failed"
            failure.output shouldContain "target failure"
        }

        test("retain misplaced API dependency target failures through the worker frame") {
            val descriptorRoot = Files.createTempDirectory("tapik-gradle-api-dependency-target-failure-")
            val descriptor =
                descriptorRoot.resolve("META-INF/services/dev.akif.tapik.common.plugin.GenerationTargetRegistry")
            Files.createDirectories(descriptor.parent)
            Files.writeString(descriptor, LinkageFailingTargetRegistry::class.qualifiedName + "\n")
            val testClasses =
                Path.of(
                    LinkageFailingTargetRegistry::class.java.protectionDomain.codeSource.location
                        .toURI()
                )
            val project = generationProject()
            project.writeBuild(
                tapikBlock =
                    """
                    target('misplaced', 'missing') {
                    }
                    """.trimIndent(),
                apiDependencies =
                    """
                    tapikApiDependency 'dev.akif:tapik-example-contract:$gradleTestTapikVersion'
                    tapikApiDependency files('${descriptorRoot.gradleGroovyPath()}', '${testClasses.gradleGroovyPath()}')
                    """.trimIndent()
            )

            val failure = project.runAndFail("tapikGenerate")

            failure.output shouldContain "tapik execution 'misplaced' for target 'missing' failed"
            failure.output shouldContain "Failed to load generation target providers from tapikApiDependencyClasspath"
            failure.output shouldContain "target providers belong in tapikTarget"
            failure.output shouldContain "missing target dependency"
        }
    })

private fun linkageFailingTargetDependency(): String {
    val descriptorRoot = Files.createTempDirectory("tapik-gradle-linkage-failing-target-")
    val descriptor =
        descriptorRoot.resolve("META-INF/services/dev.akif.tapik.common.plugin.GenerationTargetRegistry")
    Files.createDirectories(descriptor.parent)
    Files.writeString(descriptor, LinkageFailingTargetRegistry::class.qualifiedName + "\n")
    val testClasses =
        Path.of(
            LinkageFailingTargetRegistry::class.java.protectionDomain.codeSource.location
                .toURI()
        )
    return "tapikTarget files('${descriptorRoot.gradleGroovyPath()}', '${testClasses.gradleGroovyPath()}')"
}
