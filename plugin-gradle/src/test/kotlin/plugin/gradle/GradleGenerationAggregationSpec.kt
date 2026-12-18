package dev.akif.tapik.plugin.gradle

import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.GeneratedArtifact
import dev.akif.tapik.common.plugin.GenerationResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.nio.file.Path

class GradleGenerationAggregationSpec :
    FunSpec({
        test("route artifact kinds and preserve execution and artifact order") {
            val aggregate =
                aggregateGradleGenerationResults(
                    listOf(
                        GradleExecutionGeneration(
                            "client",
                            GenerationResult(
                                listOf(
                                    artifact("Client.kt", ArtifactKind.SOURCE, "client"),
                                    artifact("client.properties", ArtifactKind.RESOURCE, "resource")
                                )
                            )
                        ),
                        GradleExecutionGeneration(
                            "docs",
                            GenerationResult(listOf(artifact("openapi.json", ArtifactKind.DOCUMENTATION, "docs")))
                        )
                    )
                )

            aggregate.artifacts.map(GeneratedArtifact::relativePath) shouldContainExactly
                listOf("sources/Client.kt", "resources/client.properties", "documentation/openapi.json")
        }

        test("leave external artifacts out of the output root and route them to their execution directory") {
            val frontend = Path.of("frontend/src/api")
            val generations =
                listOf(
                    GradleExecutionGeneration(
                        "docs",
                        GenerationResult(listOf(artifact("openapi.json", ArtifactKind.DOCUMENTATION)))
                    ),
                    GradleExecutionGeneration(
                        "typescript",
                        GenerationResult(
                            listOf(
                                artifact("index.ts", ArtifactKind.EXTERNAL),
                                artifact("books.ts", ArtifactKind.EXTERNAL)
                            )
                        ),
                        externalOutputDirectory = frontend
                    )
                )

            aggregateGradleGenerationResults(
                generations
            ).artifacts.map(GeneratedArtifact::relativePath) shouldContainExactly
                listOf("documentation/openapi.json")
            externalGradleGenerations(generations, Path.of("build/generated/tapik")).single().run {
                executionName shouldBe "typescript"
                outputDirectory shouldBe frontend.toAbsolutePath()
                result.artifacts.map(GeneratedArtifact::relativePath) shouldContainExactly
                    listOf("index.ts", "books.ts")
            }
        }

        test("reject external artifacts without a directory and overlapping external directories") {
            val root = Path.of("build/generated/tapik")
            val external = GenerationResult(listOf(artifact("index.ts", ArtifactKind.EXTERNAL)))

            shouldThrow<IllegalStateException> {
                externalGradleGenerations(listOf(GradleExecutionGeneration("custom", external)), root)
            }.message shouldBe
                "tapik execution 'custom' generated external artifacts, but its execution type declares no output " +
                "directory for them"
            shouldThrow<IllegalStateException> {
                externalGradleGenerations(
                    listOf(GradleExecutionGeneration("inside", external, root.resolve("typescript"))),
                    root
                )
            }.message shouldBe
                "tapik execution 'inside' output directory ${root.resolve("typescript").toAbsolutePath()} must be " +
                "outside the task output root ${root.toAbsolutePath()}"
            shouldThrow<IllegalStateException> {
                externalGradleGenerations(
                    listOf(
                        GradleExecutionGeneration("first", external, Path.of("frontend/api")),
                        GradleExecutionGeneration("second", external, Path.of("frontend/api/admin"))
                    ),
                    root
                )
            }.message shouldBe "tapik executions 'first' and 'second' must use separate output directories"
        }

        test("merge compatible shared artifacts at their first claim") {
            val first = artifact("BooksEndpoints.kt", sharingKey = "endpoints:Books", content = "shared")
            val aggregate =
                aggregateGradleGenerationResults(
                    listOf(
                        GradleExecutionGeneration("client", GenerationResult(listOf(first))),
                        GradleExecutionGeneration("server", GenerationResult(listOf(first)))
                    )
                )

            aggregate.artifacts shouldContainExactly listOf(first.copy(relativePath = "sources/BooksEndpoints.kt"))
        }

        test("reject exclusive collisions with both execution names") {
            val failure =
                shouldThrow<IllegalStateException> {
                    aggregateGradleGenerationResults(
                        listOf(
                            GradleExecutionGeneration(
                                "first",
                                GenerationResult(listOf(artifact("api.txt", content = "first")))
                            ),
                            GradleExecutionGeneration(
                                "second",
                                GenerationResult(listOf(artifact("api.txt", content = "second")))
                            )
                        )
                    )
                }

            failure.message shouldBe
                "tapik generated path 'sources/api.txt' conflicts between executions 'first' and 'second'"
        }

        test("reject divergent content hidden behind one sharing key") {
            shouldThrow<IllegalStateException> {
                aggregateGradleGenerationResults(
                    listOf(
                        GradleExecutionGeneration(
                            "client",
                            GenerationResult(
                                listOf(artifact("Endpoint.kt", sharingKey = "endpoint", content = "client"))
                            )
                        ),
                        GradleExecutionGeneration(
                            "server",
                            GenerationResult(
                                listOf(artifact("Endpoint.kt", sharingKey = "endpoint", content = "server"))
                            )
                        )
                    )
                )
            }
        }
    })

private fun artifact(
    path: String,
    kind: ArtifactKind = ArtifactKind.SOURCE,
    content: String = path,
    sharingKey: String? = null
): GeneratedArtifact =
    GeneratedArtifact(
        relativePath = path,
        mediaType = "text/plain",
        kind = kind,
        content = content,
        sharingKey = sharingKey
    )
