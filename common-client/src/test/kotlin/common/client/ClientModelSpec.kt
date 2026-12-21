package dev.akif.tapik.common.client

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.CompiledApiReader
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.valuetypes.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class ClientModelSpec :
    FunSpec({
        val books = clientApiModel(CompiledApiReader.read(Books), "Test client")

        test("name the API property and methods in declaration order") {
            books.apiType shouldBe "dev.akif.tapik.test.fixtures.library.Books"
            books.apiProperty shouldBe "booksApi"
            books.apiDefault shouldBe "dev.akif.tapik.test.fixtures.library.Books"
            books.endpoints.map(ClientEndpointModel::methodName) shouldContainExactly listOf("list", "get", "create")
            books.endpoints.map(ClientEndpointModel::responseName) shouldContainExactly
                listOf("ListResponse", "GetResponse", "CreateResponse")
        }

        test("leave the API property without a default when the API is created from a class") {
            clientApiModel(CompiledApiReader.read(ClientClassApi()), "Test client").apiDefault shouldBe null
        }

        test("append the API property suffix to a keyword API type name without backticks") {
            clientApiModel(CompiledApiReader.read(ClientKeywords.Class), "Test client").apiProperty shouldBe "classApi"
        }

        test("keep parameters clear of the API property and locals clear of parameters and response fields") {
            val model = clientApiModel(CompiledApiReader.read(ClientLocalCollisions), "Test client")
            val endpoint = model.endpoints.single()

            endpoint.parameters.map(ClientParameter::name) shouldContainExactly
                listOf("endpoint", "response", "clientLocalCollisionsApi2")
            endpoint.localNames.toString() shouldBe
                "ClientLocalNames(endpoint=endpoint2, response=response2, body=decodedBody2, uriBuilder=uriBuilder)"
        }

        test("reach output definitions through the endpoint local, which response fields cannot shadow") {
            val output =
                clientApiModel(CompiledApiReader.read(ClientShadowingHeaders), "Test client")
                    .endpoints
                    .single()
                    .outputs
                    .single()

            output.headers.map(ClientOutputHeader::name) shouldContainExactly
                listOf("clientShadowingHeadersApi", "xTrace")
            output.definitionAccess shouldBe "endpoint.outputs._1"
            output.headers.map(ClientOutputHeader::definitionAccess) shouldContainExactly
                listOf("endpoint.outputs._1.headers._1", "endpoint.outputs._1.headers._2")
            output.bodies.single().definitionAccess shouldBe "endpoint.outputs._1.bodies._1"
        }

        test("order required parameters before optional and defaulted ones") {
            val list = books.endpoints.first()
            list.parameters.map { parameter ->
                Triple(parameter.name, parameter.type, parameter.defaultExpression)
            } shouldContainExactly
                listOf(
                    Triple("xRequestId", "java.util.UUID", null),
                    Triple("page", "kotlin.Int", "booksApi.list.uri.queries._1.presence.value"),
                    Triple(
                        "authorId",
                        "kotlin.collections.List<dev.akif.tapik.test.fixtures.library.AuthorId>?",
                        "null"
                    )
                )
            list.queries.map { query -> Triple(query.wireName, query.repeated, query.presence) } shouldContainExactly
                listOf(Triple("page", false, Default(1)), Triple("authorId", true, Optional))
        }

        test("describe request bodies and outputs through endpoint access expressions") {
            val create = books.endpoints.last()
            val body = requireNotNull(create.body)
            body.name shouldBe "body"
            body.parameterType shouldBe "dev.akif.tapik.test.fixtures.library.CreateBook"
            body.choiceTypeName shouldBe null
            body.alternatives.map(ClientBodyAlternative::definitionAccess) shouldContainExactly
                listOf("booksApi.create.input.bodies._1")
            create.outputs.map(ClientOutput::definitionAccess) shouldContainExactly
                listOf("endpoint.outputs._1", "endpoint.outputs._2")
            create.outputs.map { output -> output.variantName to output.carriesStatus } shouldContainExactly
                listOf("Created" to false, "BadRequest" to false)
            create.outputs
                .first()
                .headers
                .single()
                .name shouldBe "location"
            create.outputs.last().allowsNoBody shouldBe true
        }

        test("expose a choice type for several request body representations") {
            val upload = clientApiModel(CompiledApiReader.read(ClientChoiceBodies), "Test client").endpoints.single()
            val body = requireNotNull(upload.body)

            body.parameterType shouldBe "UploadRequestBody"
            body.optional shouldBe true
            body.alternatives.map(ClientBodyAlternative::variantName) shouldContainExactly listOf("Json", "Plain")
            upload.parameters.single().let { parameter ->
                parameter.type to parameter.defaultExpression
            } shouldBe ("UploadRequestBody?" to "null")
        }

        test("mark remaining paths and separate fixed headers from parameters") {
            val download =
                clientApiModel(
                    CompiledApiReader.read(ClientRemainingPaths),
                    "Test client"
                ).endpoints.single()

            download.paths.map { path -> path.wireName to path.remaining } shouldContainExactly
                listOf("ownerId" to false, "path" to true)
            download.paths.last().type shouldBe "kotlin.collections.List<kotlin.String>"
            download.headers.map { header -> header.wireName to header.name } shouldContainExactly
                listOf("X-Version" to null)
            download.parameters.map(ClientParameter::name) shouldContainExactly listOf("ownerId", "path")
            download.outputs
                .single()
                .fixedHeaders
                .map(ClientFixedOutputHeader::wireName) shouldContainExactly listOf("X-Kind")
        }

        test("name the client target when the API has no canonical type") {
            class LocalApi : Api()

            shouldThrow<IllegalArgumentException> {
                clientApiModel(CompiledApiReader.read(LocalApi()), "Ktor client")
            }.message shouldContain "Ktor client generation requires a canonical API type"
        }

        test("expose unmodifiable collection snapshots") {
            val create = books.endpoints.last()
            listOf(
                books.endpoints,
                create.paths,
                create.queries,
                create.headers,
                create.parameters,
                create.outputs,
                create.outputs.first().bodies,
                create.outputs.first().headers,
                create.outputs.first().fixedHeaders,
                requireNotNull(create.body).alternatives
            ).forEach { values ->
                shouldThrow<UnsupportedOperationException> {
                    @Suppress("UNCHECKED_CAST")
                    (values as MutableList<Any?>).add(null)
                }
            }
        }
    })

public object ClientRemainingPaths : Api() {
    public val download by
        get(root / "files" / path.uuid("ownerId") / path.remaining("path"))
            .header(header.string("X-Version").fixed("1"))
            .output(Status.Ok with noBody with headersOf(header.string("X-Kind").fixed("file")))
}

public object ClientChoiceBodies : Api() {
    public val upload by
        post(root / "uploads")
            .input(bodiesOf(body(MediaType.Json, textFormat), body(MediaType.PlainText, textFormat), noBody))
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

public object ClientKeywords {
    public object Class : Api() {
        public val ping by get(root / "ping")
    }
}

public object ClientLocalCollisions : Api() {
    public val search by
        get(
            root / "search" / path.string("endpoint") + query.string("response") +
                query.string("clientLocalCollisionsApi")
        ).output(Status.Ok with body(MediaType.PlainText, textFormat) with headersOf(header.string("decodedBody")))
}

public object ClientShadowingHeaders : Api() {
    public val read by
        get(root / "read")
            .output(
                Status.Ok with body(MediaType.PlainText, textFormat) with
                    headersOf(header.string("clientShadowingHeadersApi"), header.string("X-Trace"))
            )
}

public class ClientClassApi : Api() {
    public val ping by get(root / "ping")
}
