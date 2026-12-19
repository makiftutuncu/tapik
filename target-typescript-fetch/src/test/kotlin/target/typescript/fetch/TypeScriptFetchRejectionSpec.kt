package dev.akif.tapik.target.typescript.fetch

import dev.akif.tapik.*
import dev.akif.tapik.common.plugin.GenerationRequest
import dev.akif.tapik.common.plugin.targetConfigurationOf
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import dev.akif.tapik.test.fixtures.archive.Books as ArchivedBooks

class TypeScriptFetchRejectionSpec :
    FunSpec({
        test("reject methods that fetch refuses to send") {
            rejection(TsConnect) shouldBe "TsConnect.tunnel uses CONNECT, which fetch refuses to send"
            rejection(TsTrace) shouldBe "TsTrace.echo uses TRACE, which fetch refuses to send"
        }

        test("reject GET and HEAD endpoints with an encoded request body, which fetch refuses to send") {
            rejection(TsGetBody) shouldBe "TsGetBody.read sends a request body with GET, which fetch refuses to send"
            rejection(TsHeadBody) shouldBe "TsHeadBody.peek sends a request body with HEAD, which fetch refuses to send"
        }

        test("reject custom status matchers") {
            rejection(TsCustomStatus) shouldBe
                "TsCustomStatus.odd uses custom status matcher 'odd statuses', which TypeScript fetch cannot evaluate"
        }

        test("reject a Content-Type request header next to an encoded request body") {
            rejection(TsContentTypeHeader) shouldBe
                "TsContentTypeHeader.send declares request header Content-Type, which is derived from its request " +
                "body representation"
        }

        test("reject parameters and text bodies whose schema cannot be written as text") {
            rejection(TsObjectHeader) shouldBe
                "TsObjectHeader.read header 'X-Filter' uses ObjectSchema, which TypeScript fetch cannot " +
                "encode as text"
            rejection(TsObjectText) shouldBe
                "TsObjectText.read response body text/plain uses ObjectSchema, which TypeScript fetch " +
                "cannot decode from text"
        }

        test("reject request body representations with different TypeScript types") {
            rejection(TsMixedRequestBodies) shouldBe
                "TsMixedRequestBodies.send request body representations must share one TypeScript type, but were " +
                "string, number"
        }

        test("reject different schemas sharing a model name") {
            rejection(TsModelConflict) shouldBe
                "TypeScript fetch model name 'Thing' is used by different schemas 'first.Thing' and 'second.Thing' " +
                "(TsModelConflict.second response body application/json)"
        }

        test("reject a schema nested in a different schema sharing its model name") {
            rejection(TsNestedModelConflict) shouldBe
                "TypeScript fetch model name 'Thing' is used by different schemas 'second.Thing' and 'first.Thing' " +
                "(TsNestedModelConflict.read response body application/json)"
        }

        test("reject a reference to a schema that is not reached, even when another schema shares its model name") {
            rejection(TsUnresolvedReference) shouldBe
                "TypeScript fetch schemas contain unresolved references: other.Book"
        }

        test("reject APIs sharing a file name and names exported twice") {
            rejection(Books, ArchivedBooks) shouldBe
                "TypeScript fetch cannot generate 'books.ts' for API Books: the file name is already used"
            rejection(TsExportClash) shouldBe
                "TypeScript fetch generated names must be unique across models, APIs, and the runtime, but " +
                "TsExportClashClient is declared more than once"
        }

        test("reject configuration because the target has no options") {
            shouldThrow<IllegalArgumentException> {
                TypeScriptFetchTarget.generate(
                    GenerationRequest(apis = listOf(Books), configuration = targetConfigurationOf("packageName" to "x"))
                )
            }.message shouldBe "Unknown TypeScript fetch target configuration: packageName"
        }
    })

private fun rejection(vararg apis: Api): String? = shouldThrow<IllegalArgumentException> { generate(*apis) }.message

private val textString: ByteArrayFormat<String> = shape(ScalarSchema(SchemaType.STRING))

object TsConnect : Api() {
    val tunnel by connect(root / "tunnel").output(Status.Ok with noBody)
}

object TsTrace : Api() {
    val echo by trace(root / "echo").output(Status.Ok with noBody)
}

object TsCustomStatus : Api() {
    val odd by get(root / "odd").output(statusMatching("odd statuses") { it.code % 2 == 1 } with noBody)
}

object TsContentTypeHeader : Api() {
    val send by
        post(root / "send")
            .header(header.string("Content-Type"))
            .input(body(MediaType.PlainText, textString))
            .output(Status.Ok with noBody)
}

object TsObjectHeader : Api() {
    val read by
        get(root / "read")
            .header(header("X-Filter", format.string.copy(schema = ObjectSchema(emptyMap()))))
            .output(Status.Ok with noBody)
}

object TsObjectText : Api() {
    val read by get(root / "read").output(Status.Ok with body(MediaType.PlainText, shape(ObjectSchema(emptyMap()))))
}

object TsMixedRequestBodies : Api() {
    val send by
        post(root / "send")
            .input(
                bodiesOf(
                    body(MediaType.PlainText, textString),
                    body(MediaType("text/csv"), shape(ScalarSchema(SchemaType.NUMBER)))
                )
            ).output(Status.Ok with noBody)
}

object TsModelConflict : Api() {
    val first by
        get(root / "first")
            .output(Status.Ok with body(MediaType.Json, shape(ScalarSchema(SchemaType.STRING, name = "first.Thing"))))
    val second by
        get(root / "second")
            .output(Status.Ok with body(MediaType.Json, shape(ScalarSchema(SchemaType.NUMBER, name = "second.Thing"))))
}

object TsExportClash : Api() {
    val read by
        get(root / "read")
            .output(Status.Ok with body(MediaType.Json, shape(ObjectSchema(emptyMap(), name = "TsExportClashClient"))))
}

object TsGetBody : Api() {
    val read by get(root / "read").input(body(MediaType.PlainText, textString)).output(Status.Ok with noBody)
}

object TsHeadBody : Api() {
    val peek by
        head(root / "peek")
            .input(bodiesOf(body(MediaType.PlainText, textString), noBody))
            .output(Status.Ok with noBody)
}

object TsNestedModelConflict : Api() {
    val read by
        get(root / "read").output(
            Status.Ok with
                body(
                    MediaType.Json,
                    shape(
                        ObjectSchema(
                            mapOf(
                                "inner" to
                                    SchemaProperty(
                                        ObjectSchema(
                                            mapOf("count" to SchemaProperty(ScalarSchema(SchemaType.INTEGER), true)),
                                            name = "second.Thing"
                                        ),
                                        required = true
                                    )
                            ),
                            name = "first.Thing"
                        )
                    )
                )
        )
}

object TsUnresolvedReference : Api() {
    val read by
        get(root / "read").output(
            Status.Ok with
                body(
                    MediaType.Json,
                    shape(
                        ObjectSchema(
                            mapOf(
                                "related" to SchemaProperty(ReferenceSchema("other.Book"), required = false)
                            ),
                            name = "library.Book"
                        )
                    )
                )
        )
}
