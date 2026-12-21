package dev.akif.tapik.target.spring.webclient

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.GenerationResult
import dev.akif.tapik.common.plugin.TargetConfiguration
import dev.akif.tapik.common.plugin.targetConfigurationOf
import dev.akif.tapik.test.fixtures.library.Authors
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.Library
import dev.akif.tapik.test.fixtures.library.Rentals
import dev.akif.tapik.valuetypes.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.jetbrains.kotlin.cli.common.ExitCode

class WebClientTargetSpec :
    FunSpec({
        test("generate a complete suspending client from the Books API by default") {
            val result = generate(Books, "packageName" to "dev.akif.tapik.generated")

            result.client().run {
                relativePath shouldBe "dev/akif/tapik/generated/books/BooksClient.kt"
                mediaType shouldBe "text/x-kotlin"
                kind shouldBe ArtifactKind.SOURCE
                content shouldBe expected("BooksClient.kt")
            }
            result.artifacts
                .single { artifact -> artifact.relativePath.endsWith("BooksEndpoints.kt") }
                .sharingKey shouldBe
                "endpoint-types:dev.akif.tapik.generated.books:dev.akif.tapik.test.fixtures.library.Books"
            result.shouldCompile()
        }

        test("generate a complete reactive client from the Books API when coroutines are disabled") {
            val result =
                generate(Books, "packageName" to "dev.akif.tapik.generated", "coroutines" to "false")

            result.client().content shouldBe expected("BooksReactiveClient.kt")
            result.shouldCompile()
        }

        test("accept an explicitly enabled coroutines option") {
            generate(Books, "coroutines" to "true").client().content shouldContain "public suspend fun list("
        }

        test("generate and compile every shared library API in both modes") {
            listOf("true", "false").forEach { coroutines ->
                val result =
                    WebClientTarget.generate(
                        GenerationRequest(
                            apis = listOf(Books, Authors, Rentals),
                            configuration =
                                targetConfigurationOf(
                                    "packageName" to "dev.akif.tapik.generated",
                                    "coroutines" to coroutines
                                )
                        )
                    )

                result.artifacts.map { it.relativePath } shouldContainExactly
                    listOf(
                        "dev/akif/tapik/generated/books/BooksEndpoints.kt",
                        "dev/akif/tapik/generated/books/BooksClient.kt",
                        "dev/akif/tapik/generated/authors/AuthorsEndpoints.kt",
                        "dev/akif/tapik/generated/authors/AuthorsClient.kt",
                        "dev/akif/tapik/generated/rentals/RentalsEndpoints.kt",
                        "dev/akif/tapik/generated/rentals/RentalsClient.kt"
                    )
                result.artifacts.chunked(2).forEach { artifacts ->
                    val compilation = compileKotlin(*artifacts.map { artifact -> artifact.content }.toTypedArray())
                    withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
                }
            }
        }

        test("generate nested endpoint access and names for a composed API in both modes") {
            val suspending = generate(Library)
            suspending.client().content shouldContain "public suspend fun authorsList("
            suspending.client().content shouldContain "val endpoint = libraryApi.authors.list"
            suspending.shouldCompile()

            val reactive = generate(Library, "coroutines" to "false")
            reactive.client().content shouldContain "public fun authorsList("
            reactive.client().content shouldContain "): Mono<AuthorsListResponse> {"
            reactive.client().content shouldNotContain "suspend"
            reactive.client().content shouldNotContain "kotlinx.coroutines"
            reactive.shouldCompile()
        }

        test("keep response header fields from shadowing the API property in both modes") {
            generate(WebClientNamingCollisions).shouldCompile()
            generate(WebClientNamingCollisions, "coroutines" to "false").shouldCompile()
        }

        test("reject an invalid coroutines value") {
            shouldThrow<IllegalArgumentException> { generate(Books, "coroutines" to "yes") }.message shouldBe
                "Spring WebClient target 'coroutines' must be true or false, but was 'yes'"
        }

        test("reject unknown configuration") {
            shouldThrow<IllegalArgumentException> { generate(Books, "serverSuffix" to "Server") }.message shouldBe
                "Unknown Spring WebClient target configuration: serverSuffix"
        }

        test("reject a clientSuffix colliding with shared endpoint types") {
            shouldThrow<IllegalArgumentException> {
                generate(
                    Books,
                    "clientSuffix" to "Endpoints"
                )
            }.message shouldContain
                "'clientSuffix' Endpoints gives BooksEndpoints the source path of the shared endpoint types"
        }

        test("separate an API into the springwebclient segment when another API claimed its package") {
            val result =
                WebClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("packageName" to "com.example"),
                        claimedPackages = mapOf("com.example.books" to "com.other.Books")
                    )
                )

            result.client().relativePath shouldBe "com/example/books/springwebclient/BooksClient.kt"
            result.warnings.single() shouldContain "com.example.books.springwebclient"
        }
    })

private fun generate(
    api: dev.akif.tapik.Api,
    vararg configuration: Pair<String, String>
): GenerationResult =
    WebClientTarget.generate(
        GenerationRequest(
            apis = listOf(api),
            configuration =
                if (configuration.isEmpty()) {
                    TargetConfiguration()
                } else {
                    targetConfigurationOf(
                        *configuration
                    )
                }
        )
    )

private fun GenerationResult.client() = artifacts.single { artifact -> artifact.relativePath.endsWith("Client.kt") }

private fun expected(name: String): String =
    requireNotNull(WebClientTargetSpec::class.java.getResource("/spring-webclient/$name")).readText().trimEnd()

private fun GenerationResult.shouldCompile() {
    val compilation = compileKotlin(*artifacts.map { artifact -> artifact.content }.toTypedArray())
    withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
}

public object WebClientNamingCollisions : Api() {
    private val text: ByteArrayFormat<String> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                    encoder = Encoder(String::encodeToByteArray)
                ),
            schema = ScalarSchema(SchemaType.STRING)
        )

    public val shadow by
        get(root / "shadow")
            .output(
                Status.Ok with body(MediaType.PlainText, text) with
                    headersOf(header.string("webClientNamingCollisionsApi"), header.string("X-Trace"))
            )
}
