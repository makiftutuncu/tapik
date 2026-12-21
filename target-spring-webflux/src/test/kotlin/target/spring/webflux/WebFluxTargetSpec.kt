package dev.akif.tapik.target.spring.webflux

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
import java.net.URLClassLoader
import dev.akif.tapik.test.fixtures.archive.Books as ArchiveBooks

class WebFluxTargetSpec :
    FunSpec({
        test("reject APIs whose declarations clash in one generated package") {
            shouldThrow<IllegalArgumentException> {
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books, ArchiveBooks),
                        configuration = targetConfigurationOf("packageName" to "com.example.generated")
                    )
                )
            }.message shouldBe
                "Spring WebFlux APIs 'dev.akif.tapik.test.fixtures.library.Books' and " +
                "'dev.akif.tapik.test.fixtures.archive.Books' would both generate BooksEndpoints and BooksServer in " +
                "package 'com.example.generated.books'; configure a different packageName or rename one API"
        }

        test("generate every shared library API") {
            val result =
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books, Authors, Rentals),
                        configuration = targetConfigurationOf("packageName" to "dev.akif.tapik.generated")
                    )
                )

            result.artifacts.map { it.relativePath } shouldContainExactly
                listOf(
                    "dev/akif/tapik/generated/books/BooksEndpoints.kt",
                    "dev/akif/tapik/generated/books/BooksServer.kt",
                    "META-INF/tapik/spring/webflux/dev.akif.tapik.generated.books.BooksGeneratedController.properties",
                    "dev/akif/tapik/generated/authors/AuthorsEndpoints.kt",
                    "dev/akif/tapik/generated/authors/AuthorsServer.kt",
                    "META-INF/tapik/spring/webflux/dev.akif.tapik.generated.authors.AuthorsGeneratedController.properties",
                    "dev/akif/tapik/generated/rentals/RentalsEndpoints.kt",
                    "dev/akif/tapik/generated/rentals/RentalsServer.kt",
                    "META-INF/tapik/spring/webflux/dev.akif.tapik.generated.rentals.RentalsGeneratedController.properties"
                )
            result.artifacts.chunked(3).forEach { artifacts ->
                val compilation =
                    compileKotlin(
                        *artifacts.filter { it.kind == ArtifactKind.SOURCE }.map { it.content }.toTypedArray()
                    )
                withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
            }
        }

        test("separate public handlers from automatically registered Spring adapters") {
            val result =
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("packageName" to "dev.akif.tapik.generated")
                    )
                )

            result.artifacts.map { artifact -> artifact.relativePath to artifact.kind } shouldContainExactly
                listOf(
                    "dev/akif/tapik/generated/books/BooksEndpoints.kt" to ArtifactKind.SOURCE,
                    "dev/akif/tapik/generated/books/BooksServer.kt" to ArtifactKind.SOURCE,
                    (
                        "META-INF/tapik/spring/webflux/" +
                            "dev.akif.tapik.generated.books.BooksGeneratedController.properties"
                    ) to
                        ArtifactKind.RESOURCE
                )
            val source = result.generatedSource()
            val handler =
                source
                    .substringAfter("public interface BooksServer")
                    .substringBefore("\n}\n\n@RestController")
            handler shouldNotContain "org.springframework"
            handler shouldNotContain "Http("
            source shouldContain "@RestController"
            source shouldContain "internal class BooksGeneratedController("
            source shouldContain "private val handler: BooksServer"
            source shouldContain "public suspend fun list("
            source shouldNotContain "public suspend fun listHttp("
            result.artifacts.single { artifact -> artifact.kind == ArtifactKind.RESOURCE }.content shouldBe
                "handler=dev.akif.tapik.generated.books.BooksServer\n" +
                "adapter=dev.akif.tapik.generated.books.BooksGeneratedController\n"
        }

        test("configure generated type suffixes independently") {
            val result =
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration =
                            targetConfigurationOf(
                                "serverSuffix" to "Contract",
                                "controllerSuffix" to "SpringController"
                            )
                    )
                )

            result.artifacts.map { artifact -> artifact.relativePath } shouldContainExactly
                listOf(
                    "dev/akif/tapik/test/fixtures/library/books/BooksEndpoints.kt",
                    "dev/akif/tapik/test/fixtures/library/books/BooksContract.kt",
                    "META-INF/tapik/spring/webflux/dev.akif.tapik.test.fixtures.library.books.BooksSpringController.properties"
                )
            result.generatedSource().run {
                shouldContain("public interface BooksContract")
                shouldContain("internal class BooksSpringController(")
            }
        }

        test("generate a complete server from the Books API") {
            val expected =
                requireNotNull(WebFluxTargetSpec::class.java.getResource("/spring-webflux/BooksServer.kt"))
                    .readText()
                    .trimEnd()

            val result =
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("packageName" to "dev.akif.tapik.generated")
                    )
                )

            result.artifacts.single { artifact -> artifact.relativePath.endsWith("BooksServer.kt") }.run {
                relativePath shouldBe "dev/akif/tapik/generated/books/BooksServer.kt"
                mediaType shouldBe "text/x-kotlin"
                kind shouldBe ArtifactKind.SOURCE
                content shouldBe expected
                content shouldContain
                    "@RequestParam queryParameters: MultiValueMap<String, String>"
                content shouldContain "val authorIdRaw = queryParameters[\"authorId\"]"
                content shouldNotContain
                    "@RequestParam(name = \"authorId\""
            }
            result.shouldCompile()
        }

        test("generate a complete reactive server from the Books API when coroutines are disabled") {
            val expected =
                requireNotNull(WebFluxTargetSpec::class.java.getResource("/spring-webflux/BooksReactiveServer.kt"))
                    .readText()
                    .trimEnd()

            val result =
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration =
                            targetConfigurationOf(
                                "packageName" to "dev.akif.tapik.generated",
                                "coroutines" to "false"
                            )
                    )
                )

            val source =
                result.artifacts
                    .single { artifact ->
                        artifact.relativePath.endsWith(
                            "BooksServer.kt"
                        )
                    }.content
            source shouldBe expected
            source shouldNotContain "suspend"
            result.shouldCompile()
        }

        test("accept an explicitly enabled coroutines option and reject other values") {
            WebFluxTarget
                .generate(GenerationRequest(listOf(Books), targetConfigurationOf("coroutines" to "true")))
                .generatedSource() shouldContain "public suspend fun list("
            shouldThrow<IllegalArgumentException> {
                WebFluxTarget.generate(GenerationRequest(listOf(Books), targetConfigurationOf("coroutines" to "yes")))
            }.message shouldBe "Spring WebFlux target 'coroutines' must be true or false, but was 'yes'"
        }

        test("compile every shared library API and the composed API in both modes") {
            listOf("true", "false").forEach { coroutines ->
                WebFluxTarget
                    .generate(
                        GenerationRequest(
                            apis = listOf(Books, Authors, Rentals),
                            configuration =
                                targetConfigurationOf(
                                    "packageName" to "dev.akif.tapik.generated",
                                    "coroutines" to coroutines
                                )
                        )
                    ).artifacts
                    .chunked(3)
                    .forEach { artifacts -> GenerationResult(artifacts).shouldCompile() }
                WebFluxTarget
                    .generate(GenerationRequest(listOf(Library), targetConfigurationOf("coroutines" to coroutines)))
                    .shouldCompile()
            }
        }

        test("separate an API into the springwebflux segment when another API claimed its package") {
            val result =
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(Books),
                        configuration = targetConfigurationOf("packageName" to "com.example"),
                        claimedPackages = mapOf("com.example.books" to "com.other.Books")
                    )
                )

            result.artifacts
                .single { artifact -> artifact.relativePath.endsWith("BooksServer.kt") }
                .relativePath shouldBe "com/example/books/springwebflux/BooksServer.kt"
            result.warnings.single() shouldContain "com.example.books.springwebflux"
        }

        test("generate nested endpoint access and names for a composed API") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(Library)))
            val source = result.generatedSource()

            source shouldContain "public suspend fun authorsList("
            source shouldContain "public sealed interface AuthorsListResponse"
            source shouldContain "libraryApi.authors.list"
            source shouldContain "public suspend fun booksList("
            source shouldContain "libraryApi.books.list"
            source shouldContain "public suspend fun rentalsReturnBook("
            source shouldContain "libraryApi.rentals.returnBook"
            result.shouldCompile()
        }

        test("keep endpoint access intact when an optional parameter raw name overlaps it") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(WebFluxRawEndpointAccess)))
            val source = result.generatedSource()

            source shouldContain
                "pageRaw?.let { raw -> decodeRequest(webFluxRawEndpointAccessApi.pageRaw.uri.queries._1.format, raw, \"WebFluxRawEndpointAccess.pageRaw query page\") }"
            result.shouldCompile()
        }

        test("keep inclusion access intact when an optional parameter raw name overlaps it") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(WebFluxRawInclusionAccess)))
            val source = result.generatedSource()

            source shouldContain
                "pageRaw?.let { raw -> decodeRequest(webFluxRawInclusionAccessApi.pageRaw.list.uri.queries._1.format, raw, \"WebFluxRawIncluded.list query page\") }"
            result.shouldCompile()
        }

        test("preserve every request and response body representation") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(BodyAlternatives)))
            val source = result.generatedSource()

            source shouldContain "consumes = [\"application/json\", \"application/xml\"]"
            source shouldContain
                "matchesRequestMediaType(contentType, bodyAlternativesApi.echo.input.bodies._1.mediaType)"
            source shouldContain
                "matchesRequestMediaType(contentType, bodyAlternativesApi.echo.input.bodies._2.mediaType)"
            source shouldContain
                "selectResponseMediaType(accept, listOf(bodyAlternativesApi.echo.outputs._1.bodies._1.mediaType, bodyAlternativesApi.echo.outputs._1.bodies._2.mediaType))"
            source shouldContain
                "@RequestBody(required = false) bodyBytes: ByteArray? = null"
            source shouldContain "public suspend fun optionalEcho("
            source shouldContain "body: String? = null"

            result.shouldCompile()
        }

        test("negotiate the body of the selected output") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(StatusBodyAlternatives)))
            val source = result.generatedSource()

            source shouldContain
                "selectResponseMediaType(accept, listOf(statusBodyAlternativesApi.find.outputs._1.bodies._1.mediaType))"
            source shouldContain
                "selectResponseMediaType(accept, listOf(statusBodyAlternativesApi.find.outputs._2.bodies._1.mediaType))"
            source shouldContain "@GetMapping(path = [\"/optional\"])"

            result.shouldCompile()
        }

        test("apply endpoint defaults when response headers are omitted") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(DefaultResponseHeaders)))
            val source = result.generatedSource()

            source shouldContain "public val retryAfter: Int? = null"
            source shouldContain
                "response.retryAfter ?: defaultResponseHeadersApi.poll.outputs._1.headers._1.presence.value"

            result.shouldCompile()
        }

        test("generate responses for every status matcher") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(WebFluxStatusMatchers)))
            val source = result.generatedSource()

            source shouldContain "public data class OkOrAccepted("
            source shouldContain "public data class Status400To499("
            source shouldContain "public data class SuccessfulExtensionStatus("
            source shouldContain "public val status: Status"
            source shouldContain
                "require(webFluxStatusMatchersApi.selected.outputs._1.matcher.matches(response.status))"
            source shouldContain "webFluxResponse(response.status.code, headers, encodedBody)"
            result.shouldCompile()
        }

        test("decode a terminal Spring remaining-path mapping") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(WebFluxRemainingPaths)))
            val source = result.generatedSource()

            source shouldContain "path: List<String>"
            source shouldContain "@GetMapping(path = [\"/files/{ownerId}/{*path}\"])"
            source shouldContain "@PathVariable(name = \"path\") pathRaw: String"
            source shouldContain
                "decodeRequest(webFluxRemainingPathsApi.download.uri.paths._2.format, pathRaw, \"WebFluxRemainingPaths.download path path\")"
            result.shouldCompile()
        }

        test("reject response headers owned by Spring WebFlux") {
            listOf(
                BodyContentTypeResponse to "Content-Type, which is derived from its selected body representation",
                ContentLengthResponse to "Content-Length, which is managed by Spring WebFlux"
            ).forEach { (api, expected) ->
                val failure =
                    shouldThrow<IllegalArgumentException> {
                        WebFluxTarget.generate(GenerationRequest(apis = listOf(api)))
                    }

                requireNotNull(failure.message) shouldContain expected
            }
        }

        test("preserve Content-Type on bodyless responses") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(BodylessContentTypeResponse)))
            val source = result.generatedSource()

            source shouldContain "put(\"Content-Type\", listOf("
            result.shouldCompile()
        }

        test("generate content equality for aliased ByteArray response fields") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(BinaryResponses)))
            val source = result.generatedSource()

            source shouldContain "import dev.akif.tapik.target.spring.webflux.BinaryContent"
            source shouldContain "body: BinaryContent"
            source shouldContain "body.contentEquals(other.body)"
            source shouldContain "body.contentHashCode()"
            result.shouldCompile()
        }

        test("reject methods Spring WebFlux cannot map") {
            listOf(ConnectEndpoints, QueryEndpoints).forEach { api ->
                val failure =
                    shouldThrow<IllegalArgumentException> {
                        WebFluxTarget.generate(GenerationRequest(apis = listOf(api)))
                    }

                requireNotNull(failure.message) shouldContain "Spring WebFlux cannot map"
            }
        }

        test("compile request parameters named like the controller's handler and response") {
            WebFluxTarget.generate(GenerationRequest(apis = listOf(WebFluxReservedParameterNames))).shouldCompile()
        }

        test("disambiguate handlers mappings responses and endpoint property names") {
            val result = WebFluxTarget.generate(GenerationRequest(apis = listOf(WebFluxNamingCollisions)))
            val source = result.generatedSource()

            source shouldContain "webFluxNamingCollisionsApi.`find-book`"
            source shouldContain "public suspend fun findBook("
            source shouldContain "public suspend fun findBook2(): FindBookResponse2"
            source shouldContain "public suspend fun findBookHttp(): FindBookHttpResponse"
            source shouldContain "public suspend fun decodeRequest(): DecodeRequestResponse"
            source shouldContain "public suspend fun decodeRequest("
            source shouldNotContain "public suspend fun decodeRequest2("
            source shouldNotContain "private fun <Value : Any> decodeRequest("
            source shouldNotContain "public suspend fun findBookHttp2("
            result.shouldCompile()
        }

        test("reject repeated API classes and equal top-level suffixes") {
            shouldThrow<IllegalArgumentException> {
                WebFluxTarget.generate(
                    GenerationRequest(listOf(WebFluxNamespace1.Catalog(), WebFluxNamespace1.Catalog()))
                )
            }.message shouldContain "repeats API class"
            shouldThrow<IllegalArgumentException> {
                WebFluxTarget.generate(
                    GenerationRequest(
                        listOf(Books),
                        targetConfigurationOf("serverSuffix" to "Endpoint", "controllerSuffix" to "Endpoint")
                    )
                )
            }.message shouldContain "must differ"
        }

        test("keep generated identities stable across selection and independent contract builds") {
            val first = WebFluxNamespace1.Catalog()
            val second = WebFluxNamespace2.Catalog()
            val firstArtifacts = WebFluxTarget.generate(GenerationRequest(listOf(first))).artifacts
            val secondArtifacts = WebFluxTarget.generate(GenerationRequest(listOf(second))).artifacts
            val result =
                WebFluxTarget.generate(
                    GenerationRequest(
                        apis = listOf(first, second)
                    )
                )

            val sources = result.artifacts.filter { artifact -> artifact.kind == ArtifactKind.SOURCE }
            sources.map { artifact -> artifact.relativePath } shouldContainExactly
                listOf(
                    "dev/akif/tapik/target/spring/webflux/webfluxnamespace1/catalog/CatalogEndpoints.kt",
                    "dev/akif/tapik/target/spring/webflux/webfluxnamespace1/catalog/CatalogServer.kt",
                    "dev/akif/tapik/target/spring/webflux/webfluxnamespace2/catalog/CatalogEndpoints.kt",
                    "dev/akif/tapik/target/spring/webflux/webfluxnamespace2/catalog/CatalogServer.kt"
                )
            sources
                .filter { artifact -> artifact.relativePath.endsWith("Server.kt") }
                .map { artifact -> artifact.content.substringBefore(" {").substringAfterLast(' ') } shouldContainExactly
                listOf("CatalogServer", "CatalogServer")
            result.artifacts shouldBe firstArtifacts + secondArtifacts
            WebFluxTarget.generate(GenerationRequest(listOf(second, first))).artifacts shouldBe
                secondArtifacts + firstArtifacts
            result.artifacts
                .map { it.relativePath }
                .toSet()
                .size shouldBe 6
            val compilations =
                result.artifacts.chunked(3).map { artifacts ->
                    compileKotlin(
                        *artifacts.filter { it.kind == ArtifactKind.SOURCE }.map { it.content }.toTypedArray()
                    ).also { compilation ->
                        withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
                    }
                }
            URLClassLoader(
                compilations.map { it.outputDirectory.toUri().toURL() }.toTypedArray(),
                WebFluxTargetSpec::class.java.classLoader
            ).use { loader ->
                result.artifacts.filter { it.kind == ArtifactKind.RESOURCE }.forEach { descriptor ->
                    val entries =
                        descriptor.content
                            .lineSequence()
                            .filter(String::isNotBlank)
                            .associate { line -> line.substringBefore('=') to line.substringAfter('=') }
                    val handler = loader.loadClass(entries.getValue("handler"))
                    val controller = loader.loadClass(entries.getValue("adapter"))
                    handler.isInterface shouldBe true
                    controller.declaredConstructors
                        .single()
                        .parameterTypes
                        .single() shouldBe handler
                }
            }
        }
    })

private fun GenerationResult.generatedSource(): String =
    artifacts
        .filter { artifact -> artifact.kind == ArtifactKind.SOURCE }
        .joinToString("\n") { artifact -> artifact.content }

private fun GenerationResult.shouldCompile() {
    val compilation =
        compileKotlin(
            *artifacts
                .filter { artifact -> artifact.kind == ArtifactKind.SOURCE }
                .map { artifact -> artifact.content }
                .toTypedArray()
        )
    withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
}

public typealias BinaryContent = ByteArray

public object BodyAlternatives : Api() {
    private val bytes: ByteArrayFormat<String> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                    encoder = Encoder(String::encodeToByteArray)
                ),
            schema = ScalarSchema(SchemaType.STRING)
        )
    private val json = body(MediaType.Json, bytes)
    private val xml = body(MediaType.Xml, bytes)

    public val echo by
        post(root / "echo")
            .input(bodiesOf(json, xml))
            .output(Status.Ok with bodiesOf(json, xml))

    public val optionalEcho by
        post(root / "optional-echo")
            .input(bodiesOf(json, noBody))
            .output(Status.Ok with json)
}

public object WebFluxStatusMatchers : Api() {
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

public object WebFluxRemainingPaths : Api() {
    public val download by
        get(root / "files" / path.uuid("ownerId") / path.remaining("path"))
}

public object DefaultResponseHeaders : Api() {
    private val retryAfter = header.int("Retry-After").optional(default = 30)

    public val poll by
        get(root / "poll")
            .output(Status.Ok with noBody with headersOf(retryAfter))
}

public object BodyContentTypeResponse : Api() {
    private val contentType = header.string("cOnTeNt-TyPe").fixed("application/octet-stream")
    private val bytes: ByteArrayFormat<ByteArray> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { value -> DecodeResult.Success(value) },
                    encoder = Encoder { value -> value }
                ),
            schema = ScalarSchema(SchemaType.STRING, format = "binary")
        )

    public val download by
        get(root / "download")
            .output(Status.Ok with body(MediaType.OctetStream, bytes) with headersOf(contentType))
}

public object ContentLengthResponse : Api() {
    private val contentLength = header.long("content-length").fixed(0)

    public val empty by
        get(root / "empty")
            .output(Status.NoContent with noBody with headersOf(contentLength))
}

public object BodylessContentTypeResponse : Api() {
    private val contentType = header.string("Content-Type").fixed("application/json")

    public val metadata by
        head(root / "metadata")
            .output(Status.Ok with noBody with headersOf(contentType))
}

public object BinaryResponses : Api() {
    private val bytes: ByteArrayFormat<BinaryContent> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { value -> DecodeResult.Success(value) },
                    encoder = Encoder { value -> value }
                ),
            schema = ScalarSchema(SchemaType.STRING, format = "binary")
        )

    public val download by
        get(root / "download")
            .output(Status.Ok with body(MediaType.OctetStream, bytes))
}

public object StatusBodyAlternatives : Api() {
    private val bytes: ByteArrayFormat<String> =
        Format(
            codec =
                Codec(
                    decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                    encoder = Encoder(String::encodeToByteArray)
                ),
            schema = ScalarSchema(SchemaType.STRING)
        )
    private val json = body(MediaType.Json, bytes)
    private val xml = body(MediaType.Xml, bytes)

    public val find by
        get(root / "find")
            .output(Status.Ok with json)
            .output(Status.NotFound with xml)

    public val optional by
        get(root / "optional")
            .output(Status.Ok with bodiesOf(json, noBody))
}

public object ConnectEndpoints : Api() {
    public val tunnel by connect(root / "tunnel")
}

public object QueryEndpoints : Api() {
    public val inspect by query(root / "inspect")
}

public object WebFluxReservedParameterNames : Api() {
    public val search by
        get(root / "search" + query.string("handler") + query.string("response"))
            .output(Status.Ok with noBody)
}

public object WebFluxNamingCollisions : Api() {
    public val `find-book` by get(root / "hyphen" + query.string("q"))
    public val findBook by get(root / "camel")
    public val findBookHttp by get(root / "http")
    public val decodeRequest by get(root / "decode")
}

public object WebFluxRawEndpointAccess : Api() {
    public val pageRaw by get(root + query.int("page").optional())
}

public object WebFluxRawIncluded : Api() {
    public val list by get(root + query.int("page").optional(default = 1))
}

public object WebFluxRawInclusionAccess : Api() {
    public val pageRaw by including(WebFluxRawIncluded)
}

public class WebFluxNamespace1 {
    public class Catalog : Api("WebFluxCatalog1")
}

public class WebFluxNamespace2 {
    public class Catalog : Api("WebFluxCatalog2")
}
