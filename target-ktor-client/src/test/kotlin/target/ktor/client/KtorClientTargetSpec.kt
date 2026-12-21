package dev.akif.tapik.target.ktor.client

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.ArtifactWriter
import dev.akif.tapik.common.plugin.CompiledApiReader
import dev.akif.tapik.common.plugin.GeneratedArtifact
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.GenerationResult
import dev.akif.tapik.common.plugin.GenerationTargetRegistry
import dev.akif.tapik.common.plugin.claimedApiPackages
import dev.akif.tapik.common.plugin.endpointTypesArtifact
import dev.akif.tapik.common.plugin.targetConfigurationOf
import dev.akif.tapik.target.ktor.server.KtorServerTarget
import dev.akif.tapik.target.spring.restclient.RestClientTarget
import dev.akif.tapik.test.fixtures.library.Authors
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.Library
import dev.akif.tapik.test.fixtures.library.Rentals
import dev.akif.tapik.valuetypes.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jetbrains.kotlin.cli.common.ExitCode
import java.nio.file.Files
import java.util.ServiceLoader
import dev.akif.tapik.test.fixtures.archive.Books as ArchiveBooks

class KtorClientTargetSpec :
    FunSpec({
        test("separate a server for a different API from a package claimed by an earlier client execution") {
            val configuration = targetConfigurationOf("packageName" to "com.example.generated")
            val client = KtorClientTarget.generate(GenerationRequest(listOf(Books), configuration))
            val claimed = claimedApiPackages(client.artifacts.map(GeneratedArtifact::sharingKey))
            val server = KtorServerTarget.generate(GenerationRequest(listOf(ArchiveBooks), configuration, claimed))
            val sameApiServer = KtorServerTarget.generate(GenerationRequest(listOf(Books), configuration, claimed))
            val output = Files.createTempDirectory("tapik-shared-package-").apply { toFile().deleteOnExit() }

            server.artifacts.map(GeneratedArtifact::relativePath) shouldContainExactly
                listOf(
                    "com/example/generated/books/ktorserver/BooksEndpoints.kt",
                    "com/example/generated/books/ktorserver/BooksServer.kt"
                )
            server.warnings shouldContainExactly
                listOf(
                    "tapik Ktor server: generated package 'com.example.generated.books' is already used by API " +
                        "'dev.akif.tapik.test.fixtures.library.Books' in another execution, so API " +
                        "'dev.akif.tapik.test.fixtures.archive.Books' is generated into " +
                        "'com.example.generated.books.ktorserver' instead; configure a different packageName to " +
                        "choose its package explicitly"
                )
            sameApiServer.artifacts.first().relativePath shouldBe "com/example/generated/books/BooksEndpoints.kt"
            sameApiServer.warnings shouldBe emptyList()
            client.warnings shouldBe emptyList()
            ArtifactWriter.write(client, output, owner = "client")
            ArtifactWriter.write(server, output, owner = "server")
            ArtifactWriter.write(sameApiServer, output, owner = "same-api-server")
            (client.artifacts + server.artifacts).chunked(2).forEach { artifacts ->
                artifacts.shouldCompile()
            }
        }

        test("reject APIs whose declarations clash in one generated package") {
            shouldThrow<IllegalArgumentException> {
                KtorClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books, ArchiveBooks),
                        configuration = targetConfigurationOf("packageName" to "com.example.generated")
                    )
                )
            }.message shouldBe
                "Ktor client APIs 'dev.akif.tapik.test.fixtures.library.Books' and " +
                "'dev.akif.tapik.test.fixtures.archive.Books' would both generate BooksEndpoints and BooksClient in " +
                "package 'com.example.generated.books'; configure a different packageName or rename one API"
        }

        test("register the ktor-client target for generation hosts") {
            KtorClientTarget.id shouldBe "ktor-client"
            ServiceLoader
                .load(GenerationTargetRegistry::class.java)
                .flatMap { registry -> registry.targets }
                .map { target -> target.id } shouldContain "ktor-client"
        }

        test("generate and compile every shared library API") {
            val result = KtorClientTarget.generate(GenerationRequest(apis = listOf(Books, Authors, Rentals, Library)))

            result.artifacts.map { artifact -> artifact.relativePath to artifact.kind } shouldContainExactly
                listOf("Books", "Authors", "Rentals", "Library").flatMap { api ->
                    val directory = "dev/akif/tapik/test/fixtures/library/${api.lowercase()}"
                    listOf(
                        "$directory/${api}Endpoints.kt" to ArtifactKind.SOURCE,
                        "$directory/${api}Client.kt" to ArtifactKind.SOURCE
                    )
                }
            result.artifacts.chunked(2).forEach { artifacts -> artifacts.shouldCompile() }
        }

        test("match the Books client snapshot") {
            KtorClientTarget.generate(GenerationRequest(apis = listOf(Books))).clientSource() shouldBe
                resource("/ktor-client/BooksClient.kt")
        }

        test("share endpoint types and method signatures with the RestClient client") {
            val ktor = KtorClientTarget.generate(GenerationRequest(apis = listOf(Books)))
            val restClient = RestClientTarget.generate(GenerationRequest(apis = listOf(Books)))

            ktor.artifacts.first() shouldBe
                endpointTypesArtifact(
                    CompiledApiReader.read(Books),
                    "dev.akif.tapik.test.fixtures.library.books"
                )
            ktor.artifacts.first() shouldBe restClient.artifacts.first()
            ktor.clientSource().signatures() shouldBe restClient.clientSource().signatures()
        }

        test("apply package and suffix configuration") {
            val result =
                KtorClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration =
                            targetConfigurationOf(
                                "packageName" to "com.example.generated",
                                "clientSuffix" to "KtorClient"
                            )
                    )
                )

            result.artifacts.map(GeneratedArtifact::relativePath) shouldContainExactly
                listOf(
                    "com/example/generated/books/BooksEndpoints.kt",
                    "com/example/generated/books/BooksKtorClient.kt"
                )
            result.clientSource() shouldContain "public interface BooksKtorClient {"
        }

        test("reject invalid configuration and repeated API classes") {
            listOf(
                targetConfigurationOf("serverSuffix" to "Server") to
                    "Unknown Ktor client target configuration: serverSuffix",
                targetConfigurationOf("packageName" to "1invalid") to "'packageName' must be a valid Kotlin package",
                targetConfigurationOf("clientSuffix" to "not valid") to
                    "'clientSuffix' must be a valid Kotlin identifier"
            ).forEach { (configuration, expected) ->
                shouldThrow<IllegalArgumentException> {
                    KtorClientTarget.generate(GenerationRequest(apis = listOf(Books), configuration = configuration))
                }.message shouldContain expected
            }
            shouldThrow<IllegalArgumentException> {
                KtorClientTarget.generate(GenerationRequest(apis = listOf(Books, Books)))
            }.message shouldContain "repeats API class"
        }

        test("reject request headers that Ktor manages with the endpoint and reason") {
            listOf(
                KtorClientContentLengthRequest to
                    "KtorClientContentLengthRequest.send declares request header Content-Length, which is managed by Ktor",
                KtorClientTransferEncodingRequest to
                    "KtorClientTransferEncodingRequest.send declares request header Transfer-Encoding, " +
                    "which is managed by Ktor",
                KtorClientUpgradeRequest to
                    "KtorClientUpgradeRequest.send declares request header Upgrade, which is managed by Ktor",
                KtorClientBodyContentTypeRequest to
                    "KtorClientBodyContentTypeRequest.send declares request header Content-Type, " +
                    "which is derived from its request body representation"
            ).forEach { (api, expected) ->
                shouldThrow<IllegalArgumentException> {
                    KtorClientTarget.generate(GenerationRequest(apis = listOf(api)))
                }.message shouldContain expected
            }
        }

        test("compile every method, status matcher, body choice, and response header shape") {
            KtorClientTarget
                .generate(GenerationRequest(apis = listOf(KtorClientShapes, KtorClientBodylessContentType)))
                .artifacts
                .chunked(2)
                .forEach { artifacts -> artifacts.shouldCompile() }
        }

        test("compile when endpoint inputs collide with local and runtime names") {
            val result = KtorClientTarget.generate(GenerationRequest(apis = listOf(KtorClientNamingCollisions)))
            val source = result.clientSource()

            result.artifacts.shouldCompile()
            source shouldContain "response: String,"
            source shouldContain "httpClient: String,"
            source shouldContain "ktorClientNamingCollisionsApi2: String"
            source shouldContain "this.httpClient.exchangeTapik("
            source shouldContain "put(\"dev.akif.tapik.target.ktor.client.selectResponseBodyMediaType(\", listOf("
        }

        test("escape summaries and endpoint IDs in generated source") {
            KtorClientTarget.generate(GenerationRequest(apis = listOf(KtorClientEscapes))).artifacts.shouldCompile()
        }

        test("append the API property suffix to a keyword API type name without backticks") {
            val result = KtorClientTarget.generate(GenerationRequest(apis = listOf(KtorClientKeywords.Class)))

            result.clientSource() shouldContain "public val classApi:"
            result.artifacts.shouldCompile()
        }

        test("reject query names that differ only by case") {
            shouldThrow<IllegalArgumentException> {
                KtorClientTarget.generate(GenerationRequest(apis = listOf(KtorClientQueryCases)))
            }.message shouldContain "KtorClientQueryCases.cases queries 'id' and 'ID' differ only by case"
        }

        test("let bodyless outputs that declare Content-Type accept it on empty bytes") {
            val result = KtorClientTarget.generate(GenerationRequest(apis = listOf(KtorClientBodylessResponseType)))
            val source = result.clientSource()

            source.split("declaresContentType = true").size shouldBe 3
            result.artifacts.shouldCompile()
        }

        test("reject a clientSuffix colliding with shared endpoint types") {
            shouldThrow<IllegalArgumentException> {
                KtorClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("clientSuffix" to "Endpoints")
                    )
                )
            }.message shouldContain
                "'clientSuffix' Endpoints gives BooksEndpoints the source path of the shared endpoint types"
            shouldThrow<IllegalArgumentException> {
                KtorClientTarget.generate(
                    GenerationRequest(
                        apis = listOf(KtorClientSuffix),
                        configuration = targetConfigurationOf("clientSuffix" to "CallResponse")
                    )
                )
            }.message shouldContain
                "'clientSuffix' CallResponse gives KtorClientSuffixCallResponse the name of a shared endpoint type"
        }
    })

private fun List<GeneratedArtifact>.shouldCompile() {
    val compilation = compileKotlin(*map(GeneratedArtifact::content).toTypedArray())
    withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
}

private fun GenerationResult.clientSource(): String =
    artifacts.single { artifact -> !artifact.relativePath.endsWith("Endpoints.kt") }.content

private fun String.signatures(): List<String> =
    Regex("""public (?:suspend )?fun (\w+)\(([^)]*)\): (\w+)""")
        .findAll(this)
        .map { match -> match.groupValues.drop(1).joinToString("|") { it.replace(Regex("\\s+"), " ").trim() } }
        .toList()

private fun resource(path: String): String =
    requireNotNull(KtorClientTargetSpec::class.java.getResource(path)) { "Missing test resource $path" }.readText()

public object KtorClientContentLengthRequest : Api() {
    public val send by post(root / "send").header(header.long("content-length").fixed(0))
}

public object KtorClientTransferEncodingRequest : Api() {
    public val send by post(root / "send").header(header.string("Transfer-Encoding").fixed("chunked"))
}

public object KtorClientUpgradeRequest : Api() {
    public val send by get(root / "send").header(header.string("upgrade"))
}

public object KtorClientBodyContentTypeRequest : Api() {
    public val send by
        post(root / "send")
            .header(header.string("cOnTeNt-TyPe").fixed("text/plain"))
            .input(body(MediaType.PlainText, textFormat))
}

public object KtorClientBodylessContentType : Api() {
    public val send by post(root / "send").header(header.string("Content-Type").fixed("text/plain"))
}

public object KtorClientShapes : Api() {
    private val json = body(MediaType.Json, textFormat)
    private val plain = body(MediaType.PlainText, textFormat)

    public val tunnel by connect(root / "tunnel")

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
            .output(statusMatching("extension") { it.code in 290..299 } with bodiesOf(json, noBody))

    public val send by
        post(root / "send")
            .input(bodiesOf(json, plain, noBody))

    public val sendRequired by
        post(root / "send-required")
            .input(bodiesOf(json, plain))

    public val sendOptional by
        post(root / "send-optional")
            .input(bodiesOf(json, noBody))
}

public object KtorClientNamingCollisions : Api() {
    public val exchangeTapik by
        get(root / "collide" / path.string("endpoint") + query.string("response") + query.string("value").optional())
            .header(header.string("decodedBody"))
            .output(
                Status.Ok with body(MediaType.PlainText, textFormat) with
                    headersOf(header.string("response"), header.string("endpoint").optional())
            )

    public val decodeResponseBody by
        get(root / "decode")
            .output(Status.Ok with body(MediaType.PlainText, textFormat))

    public val unexpectedStatus by get(root / "unexpected")

    public val transport by
        get(
            root / "transport" + query.string("httpClient") + query.string("ktorClientNamingCollisionsApi") +
                query.string("uriBuilder") +
                query.string("dev.akif.tapik.target.ktor.client.selectResponseBodyMediaType(")
        )

    public val shadow by
        get(root / "shadow")
            .output(
                Status.Ok with body(MediaType.PlainText, textFormat) with
                    headersOf(header.string("ktorClientNamingCollisionsApi"), header.string("X-Trace"))
            )
}

public object KtorClientEscapes : Api(apiId = "Ktor\"Client${'$'}{x}") {
    public val home by
        get(root, summary = "Accepts application/* and text/*")
            .output(
                statusesOf(Status.Ok, Status.Accepted) with
                    bodiesOf(body(MediaType.PlainText, textFormat), body(MediaType.Json, textFormat))
            )
}

public object KtorClientKeywords {
    public object Class : Api() {
        public val ping by get(root / "ping")
    }
}

public object KtorClientQueryCases : Api() {
    public val cases by get(root / "cases" + query.string("id") + query.string("ID"))
}

public object KtorClientBodylessResponseType : Api() {
    private val fixedContentType = header.string("Content-Type").fixed("text/plain")

    public val fixed by get(root / "fixed").output(Status.Ok with noBody with headersOf(fixedContentType))

    public val field by
        get(root / "field").output(Status.Ok with noBody with headersOf(header.string("content-type")))

    public val plain by get(root / "plain").output(Status.Ok with noBody)
}

public object KtorClientSuffix : Api() {
    public val ktorClientSuffixCall by get(root / "call")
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
