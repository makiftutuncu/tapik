package dev.akif.tapik.target.typescript.fetch

import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.GenerationResult
import dev.akif.tapik.test.fixtures.library.Authors
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.Rentals
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.Path

class TypeScriptFetchTargetSpec :
    FunSpec({
        test("generate models, a client per API, the runtime, and an index barrel as external artifacts") {
            val result = generate(Books, Authors, Rentals)

            result.artifacts.map { artifact -> artifact.relativePath } shouldContainExactly
                listOf("models.ts", "books.ts", "authors.ts", "rentals.ts", "runtime.ts", "index.ts")
            result.artifacts.forEach { artifact ->
                artifact.kind shouldBe ArtifactKind.EXTERNAL
                artifact.mediaType shouldBe "text/x-typescript"
            }
            result.writeTo(Path.of("target/generated-typescript/library"))
        }

        test("generate every edge-case endpoint shape") {
            val result = generate(TsEdges)
            result.writeTo(Path.of("target/generated-typescript/edges"))

            result.content("tsedges.ts") shouldBe golden("tsedges.ts")
            result.content("models.ts") shouldBe golden("edge-models.ts")
        }

        test("generate endpoint names that collide with client members, and import remaining-path encoding") {
            val result = generate(TsNames)
            result.writeTo(Path.of("target/generated-typescript/names"))

            result.content("tsnames.ts") shouldBe golden("tsnames.ts")
        }

        test("generate an ES module for models even when no named schema is reached") {
            generate(TsNames).content("models.ts") shouldBe "$GENERATED_HEADER\n\nexport {};\n"
        }

        test("escape reserved model names and alias named references") {
            generate(TsModelNames).content("models.ts") shouldBe golden("reserved-models.ts")
        }

        test("generate the Books API file and its models") {
            val result = generate(Books)
            result.writeTo(Path.of("target/generated-typescript/books"))

            result.content("books.ts") shouldBe golden("books.ts")
            result.content("models.ts") shouldBe golden("models.ts")
            result.content("index.ts") shouldBe golden("index.ts")
            result.content("runtime.ts") shouldBe
                requireNotNull(TypeScriptFetchTarget::class.java.getResource("runtime.ts")).readText()
        }
    })

internal fun generate(vararg apis: dev.akif.tapik.Api): GenerationResult =
    TypeScriptFetchTarget.generate(GenerationRequest(apis = apis.toList()))

internal fun GenerationResult.content(path: String): String = artifacts.single { it.relativePath == path }.content

internal fun GenerationResult.writeTo(directory: Path): Path {
    Files.createDirectories(directory)
    artifacts.forEach { artifact -> Files.writeString(directory.resolve(artifact.relativePath), artifact.content) }
    return directory
}

private fun golden(name: String): String =
    requireNotNull(TypeScriptFetchTargetSpec::class.java.getResource("/typescript-fetch/$name")) {
        "Missing golden file $name"
    }.readText()
