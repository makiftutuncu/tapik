package dev.akif.tapik.target.java.httpclient

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.GenerationResult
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

class JavaHttpClientTargetSpec :
    FunSpec({
        test("generate a complete blocking client from the Books API") {
            val result =
                JavaHttpClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("packageName" to "dev.akif.tapik.generated")
                    )
                )

            result.client().run {
                relativePath shouldBe "dev/akif/tapik/generated/books/BooksClient.kt"
                mediaType shouldBe "text/x-kotlin"
                kind shouldBe ArtifactKind.SOURCE
                content shouldBe
                    requireNotNull(javaClass.getResource("/java-httpclient/BooksClient.kt")).readText().trimEnd()
            }
            result.artifacts
                .single { artifact -> artifact.relativePath.endsWith("BooksEndpoints.kt") }
                .sharingKey shouldBe
                "endpoint-types:dev.akif.tapik.generated.books:dev.akif.tapik.test.fixtures.library.Books"
            result.shouldCompile()
        }

        test("generate and compile every shared library API") {
            val result =
                JavaHttpClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books, Authors, Rentals),
                        configuration = targetConfigurationOf("packageName" to "dev.akif.tapik.generated")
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

        test("generate nested endpoint access for a composed API") {
            val result = JavaHttpClientTarget.generate(GenerationRequest(apis = listOf(Library)))
            val source = result.client().content

            source shouldContain "public fun authorsList("
            source shouldContain "val endpoint = libraryApi.authors.list"
            source shouldNotContain "suspend"
            result.shouldCompile()
        }

        test("generate every supported endpoint shape, including QUERY and request-body choices") {
            val result = JavaHttpClientTarget.generate(GenerationRequest(apis = listOf(JavaHttpClientShapes)))
            val source = result.client().content

            source shouldContain "public fun search("
            source shouldContain "body: SendRequestBody? = null"
            source shouldContain "decodeOptionalResponseHeader("
            source shouldContain "requireFixedResponseHeader("
            result.shouldCompile()
        }

        test("keep generated code compiling when inputs collide with runtime and local names") {
            val result = JavaHttpClientTarget.generate(GenerationRequest(apis = listOf(JavaHttpClientNamingCollisions)))

            result.shouldCompile()
            result.client().content shouldContain
                "put(\"dev.akif.tapik.target.java.httpclient.selectResponseBodyMediaType(\", listOf("
        }

        test("reject CONNECT, which HttpClient cannot send") {
            shouldThrow<IllegalArgumentException> {
                JavaHttpClientTarget.generate(GenerationRequest(apis = listOf(JavaHttpClientConnect)))
            }.message shouldBe "JavaHttpClientConnect.tunnel uses CONNECT, which Java HttpClient cannot send"
        }

        test("reject request headers that HttpClient manages") {
            listOf("Connection", "content-length", "Expect", "Host", "Upgrade").forEach { name ->
                shouldThrow<IllegalArgumentException> {
                    JavaHttpClientTarget.generate(GenerationRequest(apis = listOf(JavaHttpClientHeader(name))))
                }.message shouldContain "declares request header"
            }
        }

        test("reject Content-Type on a request with a body, but allow it on a bodyless request") {
            shouldThrow<IllegalArgumentException> {
                JavaHttpClientTarget.generate(GenerationRequest(apis = listOf(JavaHttpClientBodyContentType)))
            }.message shouldBe
                "JavaHttpClientBodyContentType.send declares request header Content-Type, which is derived from its " +
                "request body representation"
            JavaHttpClientTarget
                .generate(
                    GenerationRequest(apis = listOf(JavaHttpClientBodylessContentType))
                ).shouldCompile()
        }

        test("reject unknown configuration and a clientSuffix colliding with shared endpoint types") {
            shouldThrow<IllegalArgumentException> {
                JavaHttpClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("coroutines" to "true")
                    )
                )
            }.message shouldBe "Unknown Java HttpClient target configuration: coroutines"
            shouldThrow<IllegalArgumentException> {
                JavaHttpClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("clientSuffix" to "Endpoints")
                    )
                )
            }.message shouldContain
                "'clientSuffix' Endpoints gives BooksEndpoints the source path of the shared endpoint types"
        }

        test("separate an API into the javahttpclient segment when another API claimed its package") {
            val result =
                JavaHttpClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("packageName" to "com.example"),
                        claimedPackages = mapOf("com.example.books" to "com.other.Books")
                    )
                )

            result.client().relativePath shouldBe "com/example/books/javahttpclient/BooksClient.kt"
            result.warnings.single() shouldContain "com.example.books.javahttpclient"
        }
    })

private fun GenerationResult.client() = artifacts.single { artifact -> artifact.relativePath.endsWith("Client.kt") }

private fun GenerationResult.shouldCompile() {
    val compilation = compileKotlin(*artifacts.map { artifact -> artifact.content }.toTypedArray())
    withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
}

public object JavaHttpClientShapes : Api() {
    private val json = body(MediaType.Json, textFormat)
    private val plain = body(MediaType.PlainText, textFormat)

    public val search by query(root / "search")

    public val download by
        get(root / "files" / path.uuid("ownerId") / path.remaining("path"))
            .header(header.string("X-Trace").optional())
            .header(header.int("X-Limit").optional(default = 10))
            .output(
                statusesOf(Status.Ok, Status.Accepted) with bodiesOf(json, plain, noBody) with
                    headersOf(
                        header.string("X-Required"),
                        header.string("X-Optional").optional(),
                        header.int("X-Defaulted").optional(default = 1),
                        header.string("X-Fixed").fixed("yes")
                    )
            ).output(statusesIn(400..499) with plain)

    public val send by
        post(root / "send")
            .input(bodiesOf(json, plain, noBody))
}

public object JavaHttpClientNamingCollisions : Api() {
    public val exchange by
        get(root / "collide" / path.string("endpoint") + query.string("response") + query.string("baseUri"))
            .header(header.string("decodedBody"))
            .output(Status.Ok with body(MediaType.PlainText, textFormat) with headersOf(header.string("response")))

    public val transport by
        get(
            root / "transport" + query.string("javaHttpClientTransport") +
                query.string("javaHttpClientNamingCollisionsApi") +
                query.string("dev.akif.tapik.target.java.httpclient.selectResponseBodyMediaType(")
        )

    public val unexpectedStatus by get(root / "unexpected")

    public val shadow by
        get(root / "shadow")
            .output(
                Status.Ok with body(MediaType.PlainText, textFormat) with
                    headersOf(header.string("javaHttpClientNamingCollisionsApi"), header.string("X-Trace"))
            )
}

public object JavaHttpClientConnect : Api() {
    public val tunnel by connect(root / "tunnel")
}

public class JavaHttpClientHeader(
    name: String
) : Api("JavaHttpClientHeader") {
    public val send by get(root / "send").header(header.string(name).fixed("value"))
}

public object JavaHttpClientBodyContentType : Api() {
    public val send by
        post(root / "send")
            .header(header.string("cOnTeNt-TyPe").fixed("text/plain"))
            .input(body(MediaType.PlainText, textFormat))
}

public object JavaHttpClientBodylessContentType : Api() {
    public val send by post(root / "send").header(header.string("Content-Type").fixed("text/plain"))
}

private val textFormat: ByteArrayFormat<String> =
    Format(
        codec =
            Codec(
                decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                encoder = Encoder(String::encodeToByteArray)
            ),
        schema = ScalarSchema(SchemaType.STRING)
    )
