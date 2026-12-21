package dev.akif.tapik.target.spring.restclient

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
import dev.akif.tapik.test.fixtures.archive.Books as ArchiveBooks

class RestClientTargetSpec :
    FunSpec({
        test("reject APIs whose declarations clash in one generated package") {
            shouldThrow<IllegalArgumentException> {
                RestClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books, ArchiveBooks),
                        configuration = targetConfigurationOf("packageName" to "com.example.generated")
                    )
                )
            }.message shouldBe
                "Spring RestClient APIs 'dev.akif.tapik.test.fixtures.library.Books' and " +
                "'dev.akif.tapik.test.fixtures.archive.Books' would both generate BooksEndpoints and BooksClient in " +
                "package 'com.example.generated.books'; configure a different packageName or rename one API"
        }

        test("generate every shared library API") {
            val result =
                RestClientTarget.generate(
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

        test("generate a complete client from the Books API") {
            val expected =
                requireNotNull(RestClientTargetSpec::class.java.getResource("/spring-restclient/BooksClient.kt"))
                    .readText()
                    .trimEnd()

            val result =
                RestClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("packageName" to "dev.akif.tapik.generated")
                    )
                )

            result.artifacts.single { artifact -> artifact.relativePath.endsWith("BooksClient.kt") }.run {
                relativePath shouldBe "dev/akif/tapik/generated/books/BooksClient.kt"
                mediaType shouldBe "text/x-kotlin"
                kind shouldBe ArtifactKind.SOURCE
                content shouldBe expected
            }
            result.artifacts
                .single { artifact ->
                    artifact.relativePath.endsWith("BooksEndpoints.kt")
                }.sharingKey shouldBe
                "endpoint-types:dev.akif.tapik.generated.books:dev.akif.tapik.test.fixtures.library.Books"
            result.shouldCompile()
        }

        test("generate nested endpoint access and names for a composed API") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(Library)))
            val source = result.generatedSource()

            source shouldContain "public fun authorsList("
            source shouldContain "public sealed interface AuthorsListResponse"
            source shouldContain "val endpoint = libraryApi.authors.list"
            source shouldContain "public fun booksList("
            source shouldContain "val endpoint = libraryApi.books.list"
            source shouldContain "public fun rentalsReturnBook("
            source shouldContain "val endpoint = libraryApi.rentals.returnBook"
            result.shouldCompile()
        }

        test("generate content equality for aliased ByteArray response fields") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(BinaryDownloads)))
            val source = result.generatedSource()

            source shouldContain "import dev.akif.tapik.target.spring.restclient.BinaryContent"
            source shouldContain "body: BinaryContent"
            source shouldContain "body.contentEquals(other.body)"
            source shouldContain "body.contentHashCode()"
            result.shouldCompile()
        }

        test("validate fixed response headers without exposing response fields") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(FixedResponses)))
            val source = result.generatedSource()

            source shouldContain "public data object Ok : CheckResponse"
            source shouldContain "requireFixedResponseHeader("
            result.shouldCompile()
        }

        test("generate uniform response body conformance checks") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(ResponseConformance)))
            val source = result.generatedSource()

            source shouldContain "selectResponseBodyMediaType("
            source shouldContain "offered = emptyList()"
            source shouldContain "offered = listOf("
            result.shouldCompile()
        }

        test("make a request body representation explicit when an input has multiple media types") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(RequestBodyAlternatives)))
            val source = result.generatedSource()

            source shouldContain "public sealed interface SendRequestBody"
            source shouldContain "public data class Json("
            source shouldContain "public data class Json2("
            source shouldContain "public data class Xml("
            source shouldContain "public val body: String"
            source shouldContain "body: SendRequestBody? = null"
            source shouldContain "is SendRequestBody.Json -> RestClientRequestBody("
            source shouldContain "requestBodyAlternativesApi.send.input.bodies._1.mediaType"
            source shouldContain "requestBodyAlternativesApi.send.input.bodies._1.format.encode(requestBody.body)"
            source shouldContain "is SendRequestBody.Json2 -> RestClientRequestBody("
            source shouldContain "requestBodyAlternativesApi.send.input.bodies._2.mediaType"
            source shouldContain "is SendRequestBody.Xml -> RestClientRequestBody("
            source shouldContain "requestBodyAlternativesApi.send.input.bodies._3.mediaType"
            source shouldContain "public sealed interface SendRequiredRequestBody"
            source shouldContain "body: SendRequiredRequestBody"
            source shouldNotContain "body: SendRequiredRequestBody? = null"
            source shouldContain "when (body) {"
            source shouldContain "requestBodyAlternativesApi.sendRequired.input.bodies._1.format.encode(body.body)"
            result.shouldCompile()
        }

        test("generate responses for every status matcher") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(RestClientStatusMatchers)))
            val source = result.generatedSource()

            source shouldContain "public data class OkOrAccepted("
            source shouldContain "public data class Status400To499("
            source shouldContain "public data class SuccessfulExtensionStatus("
            source shouldContain "public val status: Status"
            source shouldContain "OkOrAccepted(response.status)"
            source shouldContain "Status400To499(response.status)"
            source shouldContain "SuccessfulExtensionStatus(response.status)"
            result.shouldCompile()
        }

        test("append a remaining path as individually encoded segments") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(RestClientRemainingPaths)))
            val source = result.generatedSource()

            source shouldContain "path: List<String>"
            source shouldContain "restClientUri("
            source shouldContain "uri = endpoint.uri"
            source shouldContain
                "\"path\" to restClientRemainingPathsApi.download.uri.paths._2.format.encode(path)"
            source shouldNotContain "{*path}"
            result.shouldCompile()
        }

        test("disambiguate generated declarations and preserve endpoint property names") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(RestClientNamingCollisions)))
            val source = result.generatedSource()

            source shouldContain "restClientNamingCollisionsApi.`find-book`"
            source shouldContain "public fun findBook(): FindBookResponse"
            source shouldContain "public fun findBook2(): FindBookResponse2"
            source shouldContain "public fun decodeResponseBody(): DecodeResponseBodyResponse"
            source shouldNotContain "public fun decodeResponseBody2("
            source shouldNotContain "private fun <Value : Any> decodeResponseBody("
            result.shouldCompile()
        }

        test("append the API property suffix to a keyword API type name without backticks") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(RestClientKeywords.Class)))

            result.generatedSource() shouldContain "classApi"
            result.generatedSource() shouldNotContain "`class`Api"
            result.shouldCompile()
        }

        test("compile when endpoint inputs collide with local names and the transport property") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(RestClientLocalCollisions)))
            val source = result.generatedSource()

            source shouldContain "response: String,"
            source shouldContain "restClientTransport: String,"
            source shouldContain "restClientLocalCollisionsApi2: String"
            source shouldContain "this.restClientTransport.exchange("
            result.shouldCompile()
        }

        test("escape summaries and endpoint IDs in generated source") {
            RestClientTarget.generate(GenerationRequest(apis = listOf(RestClientEscapes))).shouldCompile()
        }

        test("let bodyless outputs that declare Content-Type accept it on empty bytes") {
            val result = RestClientTarget.generate(GenerationRequest(apis = listOf(RestClientBodylessResponseType)))

            result.generatedSource().split("declaresContentType = true").size shouldBe 2
            result.shouldCompile()
        }

        test("reject a clientSuffix colliding with shared endpoint types") {
            shouldThrow<IllegalArgumentException> {
                RestClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("clientSuffix" to "Endpoints")
                    )
                )
            }.message shouldContain
                "'clientSuffix' Endpoints gives BooksEndpoints the source path of the shared endpoint types"
        }

        test("reject repeated API classes without allocating another public identity") {
            shouldThrow<IllegalArgumentException> {
                RestClientTarget.generate(
                    GenerationRequest(listOf(RestClientNamespace1.Catalog(), RestClientNamespace1.Catalog()))
                )
            }.message shouldContain "repeats API class"
        }

        test("keep generated identities stable across selection and independent contract builds") {
            val first = RestClientNamespace1.Catalog()
            val second = RestClientNamespace2.Catalog()
            val firstArtifacts = RestClientTarget.generate(GenerationRequest(listOf(first))).artifacts
            val secondArtifacts = RestClientTarget.generate(GenerationRequest(listOf(second))).artifacts
            val result =
                RestClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(first, second)
                    )
                )

            result.artifacts.map { artifact -> artifact.relativePath } shouldContainExactly
                listOf(
                    "dev/akif/tapik/target/spring/restclient/restclientnamespace1/catalog/CatalogEndpoints.kt",
                    "dev/akif/tapik/target/spring/restclient/restclientnamespace1/catalog/CatalogClient.kt",
                    "dev/akif/tapik/target/spring/restclient/restclientnamespace2/catalog/CatalogEndpoints.kt",
                    "dev/akif/tapik/target/spring/restclient/restclientnamespace2/catalog/CatalogClient.kt"
                )
            result.artifacts
                .filter { artifact -> artifact.relativePath.endsWith("Client.kt") }
                .map { artifact -> artifact.content.substringBefore(" {").substringAfterLast(' ') } shouldContainExactly
                listOf("CatalogClient", "CatalogClient")
            result.artifacts shouldBe firstArtifacts + secondArtifacts
            RestClientTarget.generate(GenerationRequest(listOf(second, first))).artifacts shouldBe
                secondArtifacts + firstArtifacts
            result.artifacts.chunked(2).forEach { artifacts ->
                val compilation = compileKotlin(*artifacts.map { artifact -> artifact.content }.toTypedArray())
                withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
            }
        }
    })

private fun GenerationResult.generatedSource(): String = artifacts.joinToString("\n") { artifact -> artifact.content }

private fun GenerationResult.shouldCompile() {
    val compilation = compileKotlin(*artifacts.map { artifact -> artifact.content }.toTypedArray())
    withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
}

public typealias BinaryContent = ByteArray

public object FixedResponses : Api() {
    private val apiVersion = header.string("X-API-Version").fixed("1")

    public val check by
        get(root / "check")
            .output(Status.Ok with noBody with headersOf(apiVersion))
}

public object BinaryDownloads : Api() {
    private val binaryFormat: ByteArrayFormat<BinaryContent> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { bytes -> DecodeResult.Success(bytes) },
                    encoder = Encoder { bytes -> bytes }
                ),
            schema = ScalarSchema(SchemaType.STRING, format = "binary")
        )

    public val download by
        get(root / "download")
            .output(Status.Ok with body(MediaType.OctetStream, binaryFormat))
}

public object ResponseConformance : Api() {
    private val stringFormat: ByteArrayFormat<String> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { bytes -> DecodeResult.Success(bytes.decodeToString()) },
                    encoder = Encoder(String::encodeToByteArray)
                ),
            schema = ScalarSchema(SchemaType.STRING)
        )
    private val json = body(MediaType.Json, stringFormat)
    private val xml = body(MediaType.Xml, stringFormat)

    public val optional by
        get(root / "optional")
            .output(Status.Ok with bodiesOf(json, xml, noBody))

    public val empty by
        get(root / "empty")
            .output(Status.NoContent with noBody)
}

public object RestClientStatusMatchers : Api() {
    public val selected by
        get(root / "selected")
            .output(statusesOf(Status.Ok, Status.Accepted) with noBody)

    public val clientErrors by
        get(root / "client-errors")
            .output(statusesIn(400..499) with noBody)

    public val extensionSuccess by
        get(root / "extension-success")
            .output(statusMatching("successful extension status") { it.code in 290..299 } with noBody)
}

public object RestClientRemainingPaths : Api() {
    public val download by
        get(root / "files" / path.uuid("ownerId") / path.remaining("path"))
}

public object RequestBodyAlternatives : Api() {
    private val stringFormat: ByteArrayFormat<String> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { bytes -> DecodeResult.Success(bytes.decodeToString()) },
                    encoder = Encoder(String::encodeToByteArray)
                ),
            schema = ScalarSchema(SchemaType.STRING)
        )

    public val send by
        post(root / "send")
            .input(
                bodiesOf(
                    body(MediaType.Json, stringFormat),
                    body(MediaType("text/json"), stringFormat),
                    body(MediaType.Xml, stringFormat),
                    noBody
                )
            )

    public val sendRequired by
        post(root / "send-required")
            .input(
                bodiesOf(
                    body(MediaType.Json, stringFormat),
                    body(MediaType.Xml, stringFormat)
                )
            )
}

public object RestClientNamingCollisions : Api() {
    private val stringBody: ByteArrayFormat<String> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                    encoder = Encoder(String::encodeToByteArray)
                ),
            schema = ScalarSchema(SchemaType.STRING)
        )

    public val `find-book` by get(root / "hyphen")
    public val findBook by get(root / "camel")
    public val decodeResponseBody by
        get(root / "decode")
            .output(Status.Ok with body(MediaType.Json, stringBody))

    public val shadow by
        get(root / "shadow")
            .output(
                Status.Ok with body(MediaType.Json, stringBody) with
                    headersOf(header.string("restClientNamingCollisionsApi"), header.string("X-Trace"))
            )
}

public class RestClientNamespace1 {
    public class Catalog : Api("RestClientCatalog1")
}

public class RestClientNamespace2 {
    public class Catalog : Api("RestClientCatalog2")
}

public object RestClientBodylessResponseType : Api() {
    private val fixedContentType = header.string("Content-Type").fixed("text/plain")

    public val fixed by get(root / "fixed").output(Status.Ok with noBody with headersOf(fixedContentType))

    public val plain by get(root / "plain").output(Status.Ok with noBody)
}

public object RestClientLocalCollisions : Api() {
    public val search by
        get(
            root / "search" / path.string("endpoint") + query.string("response") + query.string("decodedBody") +
                query.string("uriBuilder") + query.string("restClientTransport") +
                query.string("restClientLocalCollisionsApi")
        ).output(
            Status.Ok with body(MediaType.PlainText, restClientText) with headersOf(header.string("X-Value").optional())
        )
}

public object RestClientEscapes : Api(apiId = "Rest\"Client${'$'}{x}") {
    public val home by
        get(root, summary = "Accepts application/* and text/*")
            .output(
                statusesOf(Status.Ok, Status.Accepted) with
                    bodiesOf(body(MediaType.PlainText, restClientText), body(MediaType.Json, restClientText))
            )
}

private val restClientText: ByteArrayFormat<String> =
    Format(
        codec =
            Codec(
                decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                encoder = Encoder(String::encodeToByteArray)
            ),
        schema = ScalarSchema(SchemaType.STRING)
    )

public object RestClientKeywords {
    public object Class : Api() {
        public val ping by get(root / "ping").output(Status.Ok with noBody)
    }
}
