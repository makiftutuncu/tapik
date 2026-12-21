package dev.akif.tapik.target.openapi

import dev.akif.tapik.*
import dev.akif.tapik.test.fixtures.library.Books
import dev.akif.tapik.test.fixtures.library.Library
import dev.akif.tapik.valuetypes.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class OpenApiSpec :
    FunSpec({
        val document = OpenApi.from(Books, version = "1.2.3")

        test("emit normalized concrete media types as JSON content keys") {
            val representation = body(MediaType("Text/Plain ; Charset=\"UTF-8\""), openApiDocumentedBody.format)
            val api =
                object : Api("NormalizedMedia") {
                    val create by post(root).input(representation).output(Status.Ok with representation)
                }
            val json = Json.parseToJsonElement(OpenApi.from(api, "1").toJson()).jsonObject
            val operation =
                json
                    .getValue("paths")
                    .jsonObject
                    .getValue("/")
                    .jsonObject
                    .getValue("post")
                    .jsonObject
            operation
                .getValue("requestBody")
                .jsonObject
                .getValue("content")
                .jsonObject.keys shouldBe
                setOf("text/plain;charset=utf-8")
            operation
                .getValue(
                    "responses"
                ).jsonObject
                .getValue("200")
                .jsonObject
                .getValue("content")
                .jsonObject.keys shouldBe
                setOf("text/plain;charset=utf-8")
        }

        test("emit catalog media types as content keys") {
            val representation = body(MediaType.GraphQlResponse, openApiDocumentedBody.format)
            val api =
                object : Api("CatalogMedia") {
                    val create by post(root).input(representation).output(Status.Ok with representation)
                }
            val operation =
                OpenApi
                    .from(api, "1")
                    .paths
                    .getValue("/")
                    .operations
                    .getValue(Method.POST)

            operation.requestBody?.content?.keys shouldBe setOf("application/graphql-response+json")
            operation.responses
                .getValue("200")
                .content.keys shouldBe setOf("application/graphql-response+json")
        }

        test("interpret API identity paths and operations") {
            document.specificationVersion shouldBe "3.2.0"
            document.info shouldBe OpenApiInfo(title = "Books", version = "1.2.3")
            document.paths.keys.toList() shouldContainExactly listOf("/books", "/books/{bookId}")

            val books = document.paths.getValue("/books")
            books.operations.keys.toList() shouldContainExactly listOf(Method.GET, Method.POST)
            books.operations.getValue(Method.GET).operationId shouldBe "Books.list"
            books.operations.getValue(Method.POST).operationId shouldBe "Books.create"
            document.paths
                .getValue("/books/{bookId}")
                .operations
                .getValue(Method.GET)
                .operationId shouldBe
                "Books.get"
        }

        test("interpret composed APIs without changing endpoint identity or order") {
            val composed = OpenApi.from(Library, version = "1.2.3")

            composed.paths.keys.toList() shouldContainExactly
                listOf(
                    "/authors",
                    "/authors/{authorId}",
                    "/books",
                    "/books/{bookId}",
                    "/rentals",
                    "/rentals/{rentalId}",
                    "/rentals/{rentalId}/return"
                )
            composed.paths
                .getValue("/authors")
                .operations
                .getValue(Method.GET)
                .operationId shouldBe "Authors.list"
            composed.paths
                .getValue("/books")
                .operations
                .getValue(Method.GET)
                .operationId shouldBe "Books.list"
            composed.paths
                .getValue("/rentals")
                .operations
                .getValue(Method.GET)
                .operationId shouldBe "Rentals.list"
        }

        test("interpret parameters in contract order") {
            val list =
                document.paths
                    .getValue("/books")
                    .operations
                    .getValue(Method.GET)
            list.parameters.map { it.name } shouldContainExactly listOf("page", "authorId", "X-Request-Id")

            val page = list.parameters[0]
            page.location shouldBe OpenApiParameterLocation.QUERY
            page.required shouldBe false
            page.schema.types shouldBe listOf("integer")
            page.schema.format shouldBe "int32"
            page.schema.defaultValue.toString() shouldBe "1"

            val authorIds = list.parameters[1]
            authorIds.required shouldBe false
            authorIds.style shouldBe "form"
            authorIds.explode shouldBe true
            authorIds.schema.types shouldBe listOf("array")
            authorIds.schema.items?.reference shouldBe "#/components/schemas/AuthorId"

            val get =
                document.paths
                    .getValue("/books/{bookId}")
                    .operations
                    .getValue(Method.GET)
            get.parameters.map { it.name } shouldContainExactly listOf("bookId", "X-Request-Id")
            get.parameters.first().required shouldBe true
            get.parameters
                .first()
                .schema.reference shouldBe
                "#/components/schemas/BookId"
        }

        test("interpret request and response bodies headers and statuses") {
            val create =
                document.paths
                    .getValue("/books")
                    .operations
                    .getValue(Method.POST)
            val requestBody = requireNotNull(create.requestBody)
            requestBody.required shouldBe true
            requestBody.content
                .getValue("application/json")
                .schema.reference shouldBe
                "#/components/schemas/CreateBook"

            create.responses.keys.toList() shouldContainExactly listOf("201", "400")
            val created = create.responses.getValue("201")
            created.description shouldBe "Created"
            created.content
                .getValue("application/json")
                .schema.reference shouldBe
                "#/components/schemas/Book"
            created.headers
                .getValue("Location")
                .schema.types shouldBe listOf("string")
            create.responses.getValue("400").content shouldBe emptyMap()
        }

        test("describe named and custom exact statuses") {
            val statuses =
                object : Api("Statuses") {
                    val inspect by
                        get(root)
                            .output(Status.Accepted with noBody)
                            .output(Status(299) with noBody)
                }

            val responses =
                OpenApi
                    .from(statuses, version = "1")
                    .paths
                    .getValue("/")
                    .operations
                    .getValue(Method.GET)
                    .responses

            responses.getValue("202").description shouldBe "Accepted"
            responses.getValue("299").description shouldBe "HTTP 299 response"
        }

        test("interpret documentation owned by parameters request bodies and responses") {
            val requestId =
                header("X-Request-Id", format.string, description = "Request trace", deprecated = true)
            val location =
                header("Location", format.string, description = "Created resource", deprecated = true)
            val documented =
                object : Api("Documented") {
                    val create by
                        post(
                            root /
                                path(
                                    "bookId",
                                    format.uuid,
                                    description = "Book identifier",
                                    deprecated = true
                                ) +
                                query("view", format.string, description = "Requested view")
                        ).header(requestId)
                            .input(openApiDocumentedBody, description = "Book changes")
                            .output(
                                (Status.Created with noBody with headersOf(location))
                                    .description("Book updated")
                            )
                }

            val operation =
                OpenApi
                    .from(documented, version = "1")
                    .paths
                    .getValue("/{bookId}")
                    .operations
                    .getValue(Method.POST)

            operation.parameters.map(OpenApiParameter::description) shouldContainExactly
                listOf("Book identifier", "Requested view", "Request trace")
            operation.parameters.map(OpenApiParameter::deprecated) shouldContainExactly listOf(true, false, true)
            requireNotNull(operation.requestBody).description shouldBe "Book changes"
            operation.responses.getValue("201").description shouldBe "Book updated"
            operation.responses.getValue("201").headers.getValue("Location").let { responseHeader ->
                responseHeader.description shouldBe "Created resource"
                responseHeader.deprecated shouldBe true
            }

            val json = OpenApi.from(documented, version = "1").toJson(pretty = false)
            json shouldContain "\"description\":\"Book identifier\""
            json shouldContain "\"description\":\"Book changes\""
            json shouldContain "\"description\":\"Book updated\""
        }

        test("hoist every named schema and preserve property flags") {
            document.components.schemas.keys
                .toList() shouldContainExactly
                listOf(
                    "AuthorId",
                    "BookId",
                    "Author",
                    "Book",
                    "CreateBook"
                )

            val book = document.components.schemas.getValue("Book")
            book.types shouldBe listOf("object")
            book.required shouldContainExactly listOf("id", "title", "authors")
            book.properties
                .getValue("authors")
                .items
                ?.reference shouldBe
                "#/components/schemas/Author"
        }

        test("interpret union schemas and discriminators") {
            val cat = ObjectSchema(emptyMap(), name = "animals.Cat")
            val dog = ObjectSchema(emptyMap(), name = "animals.Dog")
            val animal =
                UnionSchema(
                    alternatives = listOf(cat, dog),
                    discriminator =
                        SchemaDiscriminator(
                            propertyName = "kind",
                            mapping =
                                linkedMapOf(
                                    "cat" to ReferenceSchema("animals.Cat"),
                                    "dog" to ReferenceSchema("animals.Dog")
                                ),
                            defaultMapping = ReferenceSchema("animals.Dog")
                        ),
                    name = "animals.Animal"
                )
            val animals =
                object : Api("Animals") {
                    val get by get(root / "animal").output(Status.Ok with openApiBody(animal))
                    val choose by
                        get(root / "choice")
                            .output(
                                Status.Ok with
                                    openApiBody(
                                        UnionSchema(
                                            listOf(
                                                ScalarSchema(SchemaType.STRING),
                                                ScalarSchema(SchemaType.INTEGER)
                                            )
                                        )
                                    )
                            )
                }

            val generated = OpenApi.from(animals, version = "1")
            val schema = generated.components.schemas.getValue("Animal")

            schema.oneOf.map(OpenApiSchema::reference) shouldContainExactly
                listOf("#/components/schemas/Cat", "#/components/schemas/Dog")
            schema.discriminator shouldBe
                OpenApiDiscriminator(
                    propertyName = "kind",
                    mapping =
                        linkedMapOf(
                            "cat" to "#/components/schemas/Cat",
                            "dog" to "#/components/schemas/Dog"
                        ),
                    defaultMapping = "#/components/schemas/Dog"
                )
            generated.paths
                .getValue("/choice")
                .operations
                .getValue(Method.GET)
                .responses
                .getValue("200")
                .content
                .getValue("application/json")
                .schema
                .oneOf
                .map(OpenApiSchema::types) shouldContainExactly listOf(listOf("string"), listOf("integer"))

            val json = generated.toJson(pretty = false)
            json shouldContain "\"oneOf\":[{\"${'$'}ref\":\"#/components/schemas/Cat\"}"
            json shouldContain "\"discriminator\":{\"propertyName\":\"kind\""
            json shouldContain "\"defaultMapping\":\"#/components/schemas/Dog\""
        }

        test("reject OpenAPI discriminators with inline or unlisted alternatives") {
            val cat = ObjectSchema(emptyMap(), name = "Cat")
            val dog = ObjectSchema(emptyMap(), name = "Dog")
            val inline =
                UnionSchema(
                    alternatives = listOf(ScalarSchema(SchemaType.STRING), dog),
                    discriminator = SchemaDiscriminator("kind")
                )
            val unlisted =
                UnionSchema(
                    alternatives = listOf(cat, dog),
                    discriminator =
                        SchemaDiscriminator(
                            "kind",
                            mapping = mapOf("bird" to ReferenceSchema("Bird"))
                        )
                )

            val inlineApi =
                object : Api("Inline") {
                    val get by get(root / "animal").output(Status.Ok with openApiBody(inline))
                }
            val unlistedApi =
                object : Api("Unlisted") {
                    val get by get(root / "animal").output(Status.Ok with openApiBody(unlisted))
                }

            val inlineFailure = shouldThrow<OpenApiGenerationException> { OpenApi.from(inlineApi, version = "1") }
            val unlistedFailure = shouldThrow<OpenApiGenerationException> { OpenApi.from(unlistedApi, version = "1") }

            requireNotNull(inlineFailure.message) shouldContain "named or referenced"
            requireNotNull(unlistedFailure.message) shouldContain "must be a union alternative"
        }

        test("render deterministic OpenAPI 3.2 JSON") {
            val rendered = document.toJson(pretty = false)
            val root = Json.parseToJsonElement(rendered).jsonObject

            root.getValue("openapi").jsonPrimitive.content shouldBe "3.2.0"
            root
                .getValue("info")
                .jsonObject
                .getValue("title")
                .jsonPrimitive.content shouldBe "Books"
            root
                .getValue("paths")
                .jsonObject.keys
                .toList() shouldContainExactly listOf("/books", "/books/{bookId}")
            document.toJson(pretty = false) shouldBe rendered
        }

        test("render CONNECT through OpenAPI 3.2 additional operations") {
            val connections =
                object : Api("Connections") {
                    val open by connect(root / "tunnel").output(Status.Ok with noBody)
                }
            val root =
                Json.parseToJsonElement(OpenApi.from(connections, version = "1").toJson(pretty = false)).jsonObject
            val tunnel =
                root
                    .getValue("paths")
                    .jsonObject
                    .getValue("/tunnel")
                    .jsonObject

            tunnel
                .getValue("additionalOperations")
                .jsonObject
                .getValue("CONNECT")
                .jsonObject
                .getValue("operationId")
                .jsonPrimitive
                .content shouldBe "Connections.open"
        }

        test("reject duplicate operations for one path") {
            val duplicate =
                object : Api("Duplicate") {
                    val one by get(root / "books")
                    val two by get(root / "books")
                }

            shouldThrow<OpenApiGenerationException> { OpenApi.from(duplicate, version = "1") }
        }

        test("reject differently named paths with the same templated hierarchy") {
            val ambiguous =
                object : Api("Ambiguous") {
                    val byId by get(root / "books" / path.string("id"))
                    val byTitle by post(root / "books" / path.string("title"))
                }

            shouldThrow<OpenApiGenerationException> { OpenApi.from(ambiguous, version = "1") }
        }

        test("reject remaining paths with their endpoint and wildcard name") {
            val files =
                object : Api("Files") {
                    val download by get(root / "files" / path.remaining("path"))
                }

            val failure = shouldThrow<OpenApiGenerationException> { OpenApi.from(files, version = "1") }

            requireNotNull(failure.message) shouldContain "Files.download"
            requireNotNull(failure.message) shouldContain "path"
        }

        test("translate request and response headers literally") {
            val requestHeader =
                object : Api("RequestHeader") {
                    val endpoint by get(root / "books").header(Header.Authorization)
                }
            val responseHeader =
                object : Api("ResponseHeader") {
                    val endpoint by
                        get(root / "books")
                            .output(Status.Ok with noBody with headersOf(Header.ContentLength))
                }

            val requestOperation =
                OpenApi
                    .from(requestHeader, version = "1")
                    .paths
                    .getValue("/books")
                    .operations
                    .getValue(Method.GET)
            val response =
                OpenApi
                    .from(responseHeader, version = "1")
                    .paths
                    .getValue("/books")
                    .operations
                    .getValue(Method.GET)

            requestOperation.parameters.single().let { parameter ->
                parameter.name shouldBe "Authorization"
                parameter.schema.types shouldBe listOf("string")
            }
            response.responses.getValue("200").headers.getValue("Content-Length").schema.let { schema ->
                schema.types shouldBe listOf("integer")
                schema.format shouldBe "int64"
            }
        }

        test("translate enum default schemas without losing their value type") {
            val api =
                object : Api("EnumDefaults") {
                    val list by
                        get(
                            root / path.enumValue<OpenApiVisibility>("visibility") +
                                query.enumValue<OpenApiVisibility>("filter")
                        )
                }
            val parameters =
                OpenApi
                    .from(api, "1")
                    .paths
                    .getValue("/{visibility}")
                    .operations
                    .getValue(Method.GET)
                    .parameters

            parameters.map { it.schema.enumValues } shouldBe
                listOf(listOf("PUBLIC", "PRIVATE"), listOf("PUBLIC", "PRIVATE"))
        }

        test("interpret portable status matchers") {
            val statuses =
                object : Api("Statuses") {
                    val selected by get(root / "selected").output(statusesOf(Status.Ok, Status.Created) with noBody)
                    val clientErrors by get(root / "client-errors").output(statusesIn(400..499) with noBody)
                    val extensionErrors by get(root / "extension-errors").output(statusesIn(590..592) with noBody)
                }
            val paths = OpenApi.from(statuses, version = "1").paths

            paths
                .getValue("/selected")
                .operations
                .getValue(Method.GET)
                .responses.keys
                .toList() shouldContainExactly
                listOf("200", "201")
            paths
                .getValue("/client-errors")
                .operations
                .getValue(Method.GET)
                .responses.keys
                .toList() shouldContainExactly
                listOf("4XX")
            paths
                .getValue("/extension-errors")
                .operations
                .getValue(Method.GET)
                .responses.keys
                .toList() shouldContainExactly
                listOf("590", "591", "592")
        }

        test("reject a custom status matcher with its endpoint and description") {
            val custom =
                object : Api("CustomStatuses") {
                    val response by
                        get(root / "response")
                            .output(statusMatching("successful extension status") { it.code in 290..299 } with noBody)
                }

            val failure = shouldThrow<OpenApiGenerationException> { OpenApi.from(custom, version = "1") }

            requireNotNull(failure.message) shouldContain "CustomStatuses.response"
            requireNotNull(failure.message) shouldContain "successful extension status"
        }

        test("allow qualified component naming") {
            val qualified =
                OpenApi.from(
                    api = Books,
                    version = "1.2.3",
                    componentNaming = OpenApiComponentNaming.Qualified
                )

            qualified.components.schemas.keys shouldBe
                setOf(
                    "AuthorId",
                    "dev.akif.tapik.test.fixtures.library.BookId",
                    "dev.akif.tapik.test.fixtures.library.AuthorId",
                    "dev.akif.tapik.test.fixtures.library.Author",
                    "dev.akif.tapik.test.fixtures.library.Book",
                    "BookId",
                    "dev.akif.tapik.test.fixtures.library.CreateBook"
                )
        }

        test("reject invalid and conflicting schema component names") {
            val invalidName =
                object : Api("InvalidName") {
                    val endpoint by
                        get(root / "books" + query("value", format.string.named("invalid/name")))
                }
            val conflictingDefinitions =
                object : Api("ConflictingDefinitions") {
                    val endpoint by
                        get(
                            root / "books" +
                                query("text", format.string.named("Shared")) +
                                query("number", format.int.named("Shared"))
                        )
                }

            shouldThrow<OpenApiGenerationException> { OpenApi.from(invalidName, version = "1") }
            val conflict =
                shouldThrow<OpenApiGenerationException> { OpenApi.from(conflictingDefinitions, version = "1") }
            requireNotNull(conflict.message).let { message ->
                message shouldContain "ConflictingDefinitions.endpoint query parameter 'text'"
                message shouldContain "ConflictingDefinitions.endpoint query parameter 'number'"
            }
        }

        test("reject unresolved schema references") {
            val missing = format.string.copy(schema = ReferenceSchema("Missing"))
            val unresolved =
                object : Api("Unresolved") {
                    val endpoint by get(root / "books" + query("value", missing))
                }

            shouldThrow<OpenApiGenerationException> { OpenApi.from(unresolved, version = "1") }
        }
    })

private val openApiDocumentedBody: Body<String> =
    openApiBody(format.string.schema)

private fun openApiBody(schema: Schema): Body<String> =
    body(
        mediaType = MediaType.Json,
        format =
            Format(
                codec =
                    Codec(
                        decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                        encoder = Encoder(String::encodeToByteArray)
                    ),
                schema = schema
            )
    )

private enum class OpenApiVisibility {
    PUBLIC,
    PRIVATE
}
