package dev.akif.tapik.target.ktor.server

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.GenerationRequest
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.jetbrains.kotlin.cli.common.ExitCode
import java.net.URLClassLoader

/** Serves generated routes for request shapes whose Ktor defaults differ from tapik's wire semantics. */
class KtorServerEdgeCasesSpec :
    FunSpec({
        val install =
            run {
                val generated =
                    KtorServerTarget.generate(GenerationRequest(apis = listOf(KtorEdges))).artifacts.map { it.content }
                val compilation = compileKotlin(*(generated + EDGES_HANDLER).toTypedArray())
                withClue(compilation.messages) { compilation.exitCode shouldBe ExitCode.OK }
                URLClassLoader(
                    arrayOf(compilation.outputDirectory.toUri().toURL()),
                    KtorServerEdgeCasesSpec::class.java.classLoader
                ).loadClass("ktor.fixture.EdgesFixture").getMethod("install", Route::class.java)
            }

        fun edges(test: suspend ApplicationTestBuilder.() -> Unit) =
            testApplication {
                routing { route("/api") { install.invoke(null, this) } }
                test()
            }

        test("serve a root endpoint at the receiving route without a trailing slash") {
            edges {
                val response = client.get("/api")

                response.status shouldBe HttpStatusCode.OK
                response.bodyAsText() shouldBe "home"
            }
        }

        test("read path captures from the route, not a same-named query") {
            edges {
                client.get("/api/items/p1?id=q1").bodyAsText() shouldBe "path=p1 id=q1 ID=null"
            }
        }

        test("keep path captures apart from same-named captures of enclosing routes") {
            testApplication {
                routing { route("/groups/{id}") { install.invoke(null, this) } }

                client.get("/groups/g1/items/p1").bodyAsText() shouldBe "path=p1 id=null ID=null"
            }
            testApplication {
                routing { route("/groups/{path}") { install.invoke(null, this) } }

                client.get("/groups/g1/files/a/b").bodyAsText() shouldBe "a|b"
            }
        }

        test("treat path variable names as plain names rather than Ktor route syntax") {
            edges {
                client.get("/api/star/s1").bodyAsText() shouldBe "s1"
                client.get("/api/dots/d1").bodyAsText() shouldBe "d1"
                client.get("/api/pair/a/b").bodyAsText() shouldBe "a b"
            }
        }

        test("compare query names case-sensitively") {
            edges {
                client.get("/api/items/p1?ID=upper").bodyAsText() shouldBe "path=p1 id=null ID=upper"
                client.get("/api/items/p1?id=lower").bodyAsText() shouldBe "path=p1 id=lower ID=null"
                client.get("/api/items/p1?id=a+b%26c").bodyAsText() shouldBe "path=p1 id=a b&c ID=null"
            }
        }

        test("reject remaining-path captures containing an encoded slash") {
            edges {
                client.get("/api/files/a/b").bodyAsText() shouldBe "a|b"
                val response = client.get("/api/files/a%2Fb/c")

                response.status shouldBe HttpStatusCode.BadRequest
                response.bodyAsText() shouldBe
                    "Cannot decode KtorEdges.files path path: a remaining path segment must not be empty or contain '/'"
            }
        }

        test("require exactly one fixed header value equal to its encoded form") {
            edges {
                client.get("/api/fixed") { header("X-Version", "1") }.status shouldBe HttpStatusCode.OK
                client.get("/api/fixed") { header("X-Version", "01") }.status shouldBe HttpStatusCode.BadRequest
                client
                    .get("/api/fixed") {
                        headers.append("X-Version", "1")
                        headers.append("X-Version", "1")
                    }.status shouldBe HttpStatusCode.BadRequest
                val missing = client.get("/api/fixed")
                missing.status shouldBe HttpStatusCode.BadRequest
                missing.bodyAsText() shouldBe "KtorEdges.fixed header X-Version is required"
            }
        }

        test("add Accept to Vary for responses with a negotiated body only") {
            edges {
                client.get("/api").headers.getAll(HttpHeaders.Vary) shouldBe listOf("Accept")
                client.get("/api/varied").headers.getAll(HttpHeaders.Vary) shouldBe listOf("Origin", "Accept")
                client.get("/api/fixed") { header("X-Version", "1") }.headers.getAll(HttpHeaders.Vary) shouldBe null
            }
        }

        test("check an optional body for emptiness before selecting its media type") {
            edges {
                client.post("/api/upload").bodyAsText() shouldBe "none"
                client
                    .post("/api/upload") {
                        contentType(ContentType.Text.Plain)
                        setBody("text")
                    }.bodyAsText() shouldBe "text"
                val missingContentType = client.post("/api/upload") { setBody(ByteArrayContent("text".toByteArray())) }

                missingContentType.status shouldBe HttpStatusCode.UnsupportedMediaType
            }
        }

        test("negotiate against every Accept field line") {
            edges {
                val response =
                    client.get("/api") {
                        headers.append(HttpHeaders.Accept, "application/xml")
                        headers.append(HttpHeaders.Accept, "text/plain")
                    }

                response.status shouldBe HttpStatusCode.OK
            }
            ktorAccept(headersOf(HttpHeaders.Accept, listOf("application/xml", "text/plain"))) shouldBe
                "application/xml, text/plain"
            ktorAccept(headersOf()) shouldBe null
        }

        test("treat repeated Content-Type field values as unsupported") {
            ktorContentType(headersOf(), "Api.op") shouldBe null
            ktorContentType(headersOf(HttpHeaders.ContentType, "text/plain"), "Api.op") shouldBe "text/plain"
            val exception =
                shouldThrow<KtorServerException> {
                    ktorContentType(
                        headersOf(HttpHeaders.ContentType, listOf("text/plain", "application/json")),
                        "Api.op"
                    )
                }
            exception.status shouldBe 415
            exception.message shouldBe "Unsupported Content-Type text/plain, application/json for Api.op"
        }
    })

public object KtorEdges : Api() {
    public val home by
        get(root).output(Status.Ok with body(MediaType.PlainText, edgeText))

    public val item by
        get(root / "items" / path.string("id") + query.string("id").optional() + query.string("ID").optional())
            .output(Status.Ok with body(MediaType.PlainText, edgeText))

    public val files by
        get(root / "files" / path.remaining("path"))
            .output(Status.Ok with body(MediaType.PlainText, edgeText))

    public val upload by
        post(root / "upload")
            .input(bodiesOf(body(MediaType.PlainText, edgeText), noBody))
            .output(Status.Ok with body(MediaType.PlainText, edgeText))

    public val fixed by
        get(root / "fixed")
            .header(header.int("X-Version").fixed(1))
            .output(Status.Ok with noBody)

    private val varyOrigin = header.string("Vary").fixed("Origin")

    public val varied by
        get(root / "varied")
            .output(Status.Ok with body(MediaType.PlainText, edgeText) with headersOf(varyOrigin))

    public val star by
        get(root / "star" / path.string("*id"))
            .output(Status.Ok with body(MediaType.PlainText, edgeText))

    public val dots by
        get(root / "dots" / path.string("rest..."))
            .output(Status.Ok with body(MediaType.PlainText, edgeText))

    public val pair by
        get(root / "pair" / path.string("id") / path.string("ID"))
            .output(Status.Ok with body(MediaType.PlainText, edgeText))
}

private val edgeText: ByteArrayFormat<String> =
    Format(
        codec =
            Codec(
                decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                encoder = Encoder(String::encodeToByteArray)
            ),
        schema = ScalarSchema(SchemaType.STRING)
    )

private val EDGES_HANDLER: String =
    """
    @file:JvmName("EdgesFixture")

    package ktor.fixture

    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.DotsResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.FilesResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.FixedResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.HomeResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.ItemResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.KtorEdgesServer
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.PairResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.StarResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.UploadResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.VariedResponse
    import dev.akif.tapik.generated.target.ktor.server.KtorEdges.ktorEdgesRoutes
    import dev.akif.tapik.target.ktor.server.KtorEdges
    import io.ktor.server.routing.Route

    @Suppress("PARAMETER_NAME_CHANGED_ON_OVERRIDE")
    class EdgesHandler : KtorEdgesServer {
        override val ktorEdgesApi: KtorEdges = KtorEdges

        override suspend fun home(): HomeResponse = HomeResponse.Ok("home")

        override suspend fun item(path: String, lower: String?, upper: String?): ItemResponse =
            ItemResponse.Ok("path=${'$'}path id=${'$'}lower ID=${'$'}upper")

        override suspend fun files(segments: List<String>): FilesResponse = FilesResponse.Ok(segments.joinToString("|"))

        override suspend fun upload(text: String?): UploadResponse = UploadResponse.Ok(text ?: "none")

        override suspend fun fixed(): FixedResponse = FixedResponse.Ok

        override suspend fun varied(): VariedResponse = VariedResponse.Ok("varied")

        override suspend fun star(id: String): StarResponse = StarResponse.Ok(id)

        override suspend fun dots(rest: String): DotsResponse = DotsResponse.Ok(rest)

        override suspend fun pair(first: String, second: String): PairResponse = PairResponse.Ok("${'$'}first ${'$'}second")
    }

    fun install(route: Route) {
        route.ktorEdgesRoutes(EdgesHandler())
    }
    """.trimIndent()
