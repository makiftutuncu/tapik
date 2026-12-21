package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.ArtifactKind
import dev.akif.tapik.common.plugin.CompiledApiReader
import dev.akif.tapik.common.plugin.GeneratedArtifact
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.GenerationResult
import dev.akif.tapik.common.plugin.GenerationTargetRegistry
import dev.akif.tapik.common.plugin.endpointTypesArtifact
import dev.akif.tapik.common.plugin.targetConfigurationOf
import dev.akif.tapik.test.fixtures.library.Authors
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.Rentals
import dev.akif.tapik.valuetypes.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.jetbrains.kotlin.cli.common.ExitCode
import java.util.ServiceLoader
import dev.akif.tapik.test.fixtures.archive.Books as ArchiveBooks

class KtorServerTargetSpec :
    FunSpec({
        test("reject APIs whose declarations clash in one generated package") {
            shouldThrow<IllegalArgumentException> {
                KtorServerTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books, ArchiveBooks),
                        configuration = targetConfigurationOf("packageName" to "com.example.generated")
                    )
                )
            }.message shouldBe
                "Ktor server APIs 'dev.akif.tapik.test.fixtures.library.Books' and " +
                "'dev.akif.tapik.test.fixtures.archive.Books' would both generate BooksEndpoints and BooksServer in " +
                "package 'com.example.generated.books'; configure a different packageName or rename one API"
        }

        test("register the ktor-server target for generation hosts") {
            KtorServerTarget.id shouldBe "ktor-server"
            ServiceLoader
                .load(GenerationTargetRegistry::class.java)
                .flatMap { registry -> registry.targets }
                .map { target -> target.id } shouldContain "ktor-server"
        }

        test("generate and compile every shared library API") {
            val result = KtorServerTarget.generate(GenerationRequest(apis = listOf(Books, Authors, Rentals)))

            result.artifacts.map { artifact -> artifact.relativePath to artifact.kind } shouldContainExactly
                listOf("Books", "Authors", "Rentals").flatMap { api ->
                    val directory = "dev/akif/tapik/test/fixtures/library/${api.lowercase()}"
                    listOf(
                        "$directory/${api}Endpoints.kt" to ArtifactKind.SOURCE,
                        "$directory/${api}Server.kt" to ArtifactKind.SOURCE
                    )
                }
            result.artifacts.chunked(2).forEach { artifacts ->
                val compilation = compileKotlin(*artifacts.map(GeneratedArtifact::content).toTypedArray())
                withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
            }
        }

        test("match the Books server snapshot") {
            val source = KtorServerTarget.generate(GenerationRequest(apis = listOf(Books))).serverSource()

            source shouldBe resource("/ktor-server/BooksServer.kt")
        }

        test("keep the handler interface free of Ktor types and install routes on a Route") {
            val source = KtorServerTarget.generate(GenerationRequest(apis = listOf(Books))).serverSource()
            val handler = source.substringAfter("public interface BooksServer {").substringBefore("\n}")

            handler shouldContain "public suspend fun list("
            handler shouldNotContain "io.ktor"
            handler shouldNotContain "Route"
            handler shouldNotContain "ApplicationCall"
            source shouldContain "public fun Route.booksRoutes(handler: BooksServer) {"
        }

        test("share the target-neutral endpoint types source") {
            val result = KtorServerTarget.generate(GenerationRequest(apis = listOf(Books)))
            val expected =
                endpointTypesArtifact(
                    CompiledApiReader.read(Books),
                    "dev.akif.tapik.test.fixtures.library.books"
                )

            result.artifacts.first() shouldBe expected
        }

        test("apply package and suffix configuration") {
            val result =
                KtorServerTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration =
                            targetConfigurationOf(
                                "packageName" to "com.example.generated",
                                "serverSuffix" to "Handler",
                                "routesSuffix" to "Endpoints2"
                            )
                    )
                )

            result.artifacts.map(GeneratedArtifact::relativePath) shouldContainExactly
                listOf(
                    "com/example/generated/books/BooksEndpoints.kt",
                    "com/example/generated/books/BooksHandler.kt"
                )
            val source = result.serverSource()
            source shouldContain "public interface BooksHandler {"
            source shouldContain "public fun Route.booksEndpoints2(handler: BooksHandler) {"
        }

        test("reject invalid configuration and repeated API classes") {
            listOf(
                targetConfigurationOf("clientSuffix" to "Client") to
                    "Unknown Ktor server target configuration: clientSuffix",
                targetConfigurationOf("packageName" to "1invalid") to "'packageName' must be a valid Kotlin package",
                targetConfigurationOf("serverSuffix" to "not valid") to
                    "'serverSuffix' must be a valid Kotlin identifier",
                targetConfigurationOf("routesSuffix" to "") to "'routesSuffix' must be a valid Kotlin identifier"
            ).forEach { (configuration, expected) ->
                shouldThrow<IllegalArgumentException> {
                    KtorServerTarget.generate(GenerationRequest(apis = listOf(Books), configuration = configuration))
                }.message shouldContain expected
            }
            shouldThrow<IllegalArgumentException> {
                KtorServerTarget.generate(GenerationRequest(apis = listOf(Books, Books)))
            }.message shouldContain "repeats API class"
        }

        test("reject headers that Ktor manages with the endpoint and reason") {
            listOf(
                KtorContentLengthResponse to
                    "KtorContentLengthResponse.empty output 1 declares Content-Length, which is managed by Ktor",
                KtorBodyContentTypeResponse to
                    "declares Content-Type, which is derived from its selected body representation",
                KtorTransferEncodingResponse to
                    "KtorTransferEncodingResponse.chunked output 1 declares Transfer-Encoding, which is managed by Ktor",
                KtorUpgradeResponse to "KtorUpgradeResponse.upgrade output 1 declares Upgrade, which is managed by Ktor"
            ).forEach { (api, expected) ->
                shouldThrow<IllegalArgumentException> {
                    KtorServerTarget.generate(GenerationRequest(apis = listOf(api)))
                }.message shouldContain expected
            }
        }

        test("register every tapik method and Ktor tailcards for remaining paths") {
            val result = KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorMethods, KtorRemainingPaths)))
            val sources = result.artifacts.map(GeneratedArtifact::content)

            sources.joinToString() shouldContain "HttpMethod.parse(\"CONNECT\")"
            sources.joinToString() shouldContain "HttpMethod.Query"
            sources.joinToString() shouldContain "route(\"/files/{tapik.path1}/{tapik.path2...}\", HttpMethod.Get)"
            result.artifacts.chunked(2).forEach { artifacts ->
                val compilation = compileKotlin(*artifacts.map(GeneratedArtifact::content).toTypedArray())
                withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
            }
        }

        test("compile when endpoint inputs collide with adapter and runtime names") {
            val result = KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorNamingCollisions)))
            val compilation = compileKotlin(*result.artifacts.map(GeneratedArtifact::content).toTypedArray())

            withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
        }

        test("compile when queries collide with adapter temporaries and the API property") {
            val result = KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorRawNameCollisions)))
            val source = result.serverSource()
            val compilation = compileKotlin(*result.artifacts.map(GeneratedArtifact::content).toTypedArray())

            withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
            source shouldContain "accept: String,"
            source shouldContain "pageRaw: String,"
        }

        test("escape summaries and endpoint IDs in generated source") {
            val result = KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorEscapes)))
            val compilation = compileKotlin(*result.artifacts.map(GeneratedArtifact::content).toTypedArray())

            withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
        }

        test("register root endpoints without a trailing-slash selector") {
            val source = KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorEscapes))).serverSource()

            source shouldContain "method(HttpMethod.Get) {"
            source shouldNotContain "route(\"/\","
        }

        test("reject path segments that Ktor's route syntax reinterprets") {
            listOf(
                KtorWildcardLiteral to "KtorWildcardLiteral.any literal path segment '*'",
                KtorBraceLiteral to "KtorBraceLiteral.braces literal path segment '{id}'",
                KtorPercentLiteral to "KtorPercentLiteral.percent literal path segment '%zz'",
                KtorEncodedWildcardLiteral to "KtorEncodedWildcardLiteral.any literal path segment '%2a'"
            ).forEach { (api, expected) ->
                shouldThrow<IllegalArgumentException> {
                    KtorServerTarget.generate(GenerationRequest(apis = listOf(api)))
                }.message shouldContain expected
            }
        }

        test("reject endpoints registering the same method and route shape") {
            shouldThrow<IllegalArgumentException> {
                KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorDuplicateRoutes)))
            }.message shouldContain
                "KtorDuplicateRoutes.byName registers the same Ktor route as KtorDuplicateRoutes.byId: GET /items/{name}"
            KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorDistinctMethods))).artifacts.size shouldBe 2
        }

        test("reject a serverSuffix colliding with shared endpoint types") {
            shouldThrow<IllegalArgumentException> {
                KtorServerTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("serverSuffix" to "Endpoints")
                    )
                )
            }.message shouldContain
                "'serverSuffix' Endpoints gives BooksEndpoints the source path of the shared endpoint types"
            shouldThrow<IllegalArgumentException> {
                KtorServerTarget.generate(
                    GenerationRequest(
                        apis = listOf(KtorSuffix),
                        configuration = targetConfigurationOf("serverSuffix" to "HandlerResponse")
                    )
                )
            }.message shouldContain
                "'serverSuffix' HandlerResponse gives KtorSuffixHandlerResponse the name of a shared endpoint type"
        }
    })

private fun GenerationResult.serverSource(): String =
    artifacts
        .single { artifact ->
            artifact.relativePath.endsWith("Server.kt") ||
                artifact.relativePath.endsWith("Handler.kt")
        }.content

private fun resource(path: String): String =
    requireNotNull(KtorServerTargetSpec::class.java.getResource(path)) { "Missing test resource $path" }.readText()

public object KtorContentLengthResponse : Api() {
    private val contentLength = header.long("content-length").fixed(0)

    public val empty by
        get(root / "empty")
            .output(Status.Ok with noBody with headersOf(contentLength))
}

public object KtorBodyContentTypeResponse : Api() {
    private val contentType = header.string("cOnTeNt-TyPe").fixed("text/plain")

    public val text by
        get(root / "text")
            .output(Status.Ok with body(MediaType.PlainText, textFormat) with headersOf(contentType))
}

public object KtorTransferEncodingResponse : Api() {
    private val transferEncoding = header.string("Transfer-Encoding").fixed("chunked")

    public val chunked by
        get(root / "chunked")
            .output(Status.Ok with noBody with headersOf(transferEncoding))
}

public object KtorUpgradeResponse : Api() {
    private val upgradeHeader = header.string("upgrade").fixed("websocket")

    public val upgrade by
        get(root / "upgrade")
            .output(Status.SwitchingProtocols with noBody with headersOf(upgradeHeader))
}

public object KtorMethods : Api() {
    public val tunnel by connect(root / "tunnel")

    public val search by query(root / "search")

    public val trace by trace(root / "trace")
}

public object KtorRemainingPaths : Api() {
    public val download by
        get(root / "files" / path.uuid("ownerId") / path.remaining("path"))
            .output(Status.Ok with noBody)
}

public object KtorNamingCollisions : Api() {
    public val decodeRequest by
        get(
            root / "collide" / path.string("call") +
                query.string("handler") +
                query.string("response").optional() +
                query.string("headers").optional()
        ).header(header.string("encodedBody"))
            .output(Status.Ok with body(MediaType.PlainText, textFormat) with headersOf(header.string("X-Call")))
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

public object KtorRawNameCollisions : Api() {
    public val search by
        post(
            root / "search" +
                query.string("accept") +
                query.string("pageRaw") +
                query.string("page").optional() +
                query.string("ktorRawNameCollisionsApi").optional() +
                query.string("contentType").optional() +
                query.string("bodyBytes").optional()
        ).input(body(MediaType.PlainText, textFormat))
            .output(Status.Ok with body(MediaType.PlainText, textFormat))
}

public object KtorEscapes : Api(apiId = "Ktor\"Escapes${'$'}{x}") {
    public val home by
        get(root, summary = "Accepts application/* and text/*")
            .output(statusesOf(Status.Ok, Status.Accepted) with noBody)
}

public object KtorWildcardLiteral : Api() {
    public val any by get(root / "*")
}

public object KtorBraceLiteral : Api() {
    public val braces by get(root / "{id}")
}

public object KtorPercentLiteral : Api() {
    public val percent by get(root / "%zz")
}

public object KtorEncodedWildcardLiteral : Api() {
    public val any by get(root / "%2a")
}

public object KtorDuplicateRoutes : Api() {
    public val byId by get(root / "items" / path.string("id"))

    public val byName by get(root / "items" / path.string("name") + query.string("q"))
}

public object KtorDistinctMethods : Api() {
    public val read by get(root / "items" / path.string("id"))

    public val remove by delete(root / "items" / path.string("id"))
}

public object KtorSuffix : Api() {
    public val ktorSuffixHandler by get(root / "handler")
}
