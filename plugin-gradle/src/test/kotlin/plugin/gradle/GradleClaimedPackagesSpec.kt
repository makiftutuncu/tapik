package dev.akif.tapik.plugin.gradle

import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.GeneratedArtifact
import dev.akif.tapik.common.plugin.GenerationResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

class GradleClaimedPackagesSpec :
    FunSpec({
        test("pass the packages claimed by every earlier execution in declaration order") {
            val received = mutableListOf<Map<String, String>>()

            val results =
                generateInDeclarationOrder(listOf("client", "server", "docs")) { execution, claimed ->
                    received += claimed
                    when (execution) {
                        "client" -> endpointTypes("a/books", "endpoint-types:a.books:com.a.Books")
                        "server" -> endpointTypes("a/books/ktorserver", "endpoint-types:a.books.ktorserver:com.b.Books")
                        else -> GenerationResult(emptyList())
                    }
                }

            results.size shouldBe 3
            received shouldContainExactly
                listOf(
                    emptyMap(),
                    mapOf("a.books" to "com.a.Books"),
                    mapOf("a.books" to "com.a.Books", "a.books.ktorserver" to "com.b.Books")
                )
        }

        test("keep the earliest claim of a package") {
            val received = mutableListOf<Map<String, String>>()

            generateInDeclarationOrder(listOf("first", "second", "third")) { execution, claimed ->
                received += claimed
                when (execution) {
                    "first" -> endpointTypes("a/books", "endpoint-types:a.books:com.a.Books")
                    else -> endpointTypes("b/books", "endpoint-types:a.books:com.b.Books")
                }
            }

            received.last() shouldBe mapOf("a.books" to "com.a.Books")
        }
    })

private fun endpointTypes(
    directory: String,
    sharingKey: String
): GenerationResult =
    GenerationResult(
        listOf(
            GeneratedArtifact(
                relativePath = "$directory/BooksEndpoints.kt",
                mediaType = "text/x-kotlin",
                kind = ArtifactKind.SOURCE,
                content = "",
                sharingKey = sharingKey
            )
        )
    )
