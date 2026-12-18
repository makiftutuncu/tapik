package dev.akif.tapik.common.server

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.CompiledApiReader
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

class ServerModelSpec :
    FunSpec({
        val books = serverApiModel(CompiledApiReader.read(Books), "Test server")

        test("name the API property and handlers in declaration order") {
            books.apiType shouldBe "dev.akif.tapik.test.fixtures.library.Books"
            books.apiProperty shouldBe "booksApi"
            books.apiDefault shouldBe "dev.akif.tapik.test.fixtures.library.Books"
            books.endpoints.map(ServerEndpointModel::handlerName) shouldContainExactly listOf("list", "get", "create")
            books.endpoints.map(ServerEndpointModel::responseName) shouldContainExactly
                listOf("ListResponse", "GetResponse", "CreateResponse")
        }

        test("leave the API property without a default when the API is created from a class") {
            serverApiModel(CompiledApiReader.read(ServerClassApi()), "Test server").apiDefault shouldBe null
        }

        test("append the API property suffix to a keyword API type name without backticks") {
            serverApiModel(CompiledApiReader.read(KeywordApis.Class), "Test server").apiProperty shouldBe "classApi"
        }

        test("order required handler parameters before optional and defaulted ones") {
            val list = books.endpoints.first()
            list.handlerParameters.map { parameter ->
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
            list.queries.map { query -> query.rawName to query.repeated } shouldContainExactly
                listOf("pageRaw" to false, "authorIdRaw" to true)
        }

        test("describe request bodies and outputs through endpoint access expressions") {
            val create = books.endpoints.last()
            val body = requireNotNull(create.body)
            body.name shouldBe "body"
            body.rawName shouldBe "bodyBytes"
            body.contentTypeName shouldBe "contentType"
            body.alternatives.map { it.definitionAccess to it.mediaType } shouldContainExactly
                listOf("booksApi.create.input.bodies._1" to "application/json")
            create.outputs.map { output -> output.variantName to output.statusCode } shouldContainExactly
                listOf("Created" to 201, "BadRequest" to 400)
            create.outputs
                .first()
                .headers
                .single()
                .name shouldBe "location"
            create.acceptName shouldBe "accept"
            create.reservedRawNames shouldContainAll listOf("xRequestIdRaw", "bodyBytes", "contentType", "accept")
        }

        test("mark remaining paths while keeping tapik's path template spelling") {
            val model = serverApiModel(CompiledApiReader.read(ServerRemainingPaths), "Test server")
            val download = model.endpoints.single()
            download.pathTemplate shouldBe "/files/{ownerId}/{*path}"
            download.paths.map { path -> path.wireName to path.remaining } shouldContainExactly
                listOf("ownerId" to false, "path" to true)
            download.paths.last().type shouldBe "kotlin.collections.List<kotlin.String>"
        }

        test("name the server target in shared diagnostics") {
            shouldThrow<IllegalArgumentException> {
                serverApiModel(CompiledApiReader.read(ServerContentLengthResponse), "Ktor")
            }.message shouldContain "declares Content-Length, which is managed by Ktor"
        }

        test("expose unmodifiable collection snapshots") {
            val create = books.endpoints.last()
            listOf(
                books.endpoints,
                create.queries,
                create.headers,
                create.handlerParameters,
                create.outputs,
                create.outputs.first().headers,
                requireNotNull(create.body).alternatives
            ).forEach { values ->
                shouldThrow<UnsupportedOperationException> {
                    @Suppress("UNCHECKED_CAST")
                    (values as MutableList<Any?>).add(null)
                }
            }
            shouldThrow<UnsupportedOperationException> {
                @Suppress("UNCHECKED_CAST")
                (create.reservedRawNames as MutableSet<String>).add("extra")
            }
        }
    })

public object ServerRemainingPaths : Api() {
    public val download by
        get(root / "files" / path.uuid("ownerId") / path.remaining("path"))
}

public object ServerContentLengthResponse : Api() {
    private val contentLength = header.long("content-length").fixed(0)

    public val empty by
        get(root / "empty")
            .output(Status.Ok with noBody with headersOf(contentLength))
}

public object KeywordApis {
    public object Class : Api() {
        public val ping by get(root / "ping")
    }
}

public class ServerClassApi : Api() {
    public val ping by get(root / "ping")
}
