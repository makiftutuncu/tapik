package dev.akif.tapik.common.server

import dev.akif.tapik.*
import dev.akif.tapik.valuetypes.DecodeError
import dev.akif.tapik.valuetypes.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class RequestDecodingSpec :
    FunSpec({
        test("decode scalar repeated and body request values") {
            decodeRequest(stringFormat, "book", "Books.get query title", ::fail) shouldBe "book"
            decodeRequest(stringsFormat, listOf("fiction", "history"), "Books.list query tag", ::fail) shouldBe
                listOf("fiction", "history")
            decodeRequest(bytesFormat, "book".encodeToByteArray(), "Books.create body", ::fail) shouldBe "book"
        }

        test("decode slash-separated remaining paths") {
            decodeRequest(path.remaining("path").format, "draft/reports", "Files.download path path", ::fail) shouldBe
                listOf("draft", "reports")
        }

        test("report decoding failures through the target's failure function") {
            shouldThrow<TestFailure> {
                decodeRequest(failingBytesFormat, byteArrayOf(), "Books.create body", ::fail)
            }.message shouldBe "Cannot decode Books.create body: invalid body"
            shouldThrow<TestFailure> {
                decodeRequest(path.remaining("path").format, "", "Files.download path path", ::fail)
            }.message shouldBe
                "Cannot decode Files.download path path: A remaining path must contain at least one segment"
        }

        test("let exceptions thrown by decoders propagate unchanged") {
            shouldThrow<IllegalStateException> {
                decodeRequest(throwingStringFormat, "book", "Books.get query title", ::fail)
            }.message shouldBe "decoder exploded"
        }
    })

private class TestFailure(
    message: String
) : RuntimeException(message)

private fun fail(message: String): Nothing = throw TestFailure(message)

private val stringSchema: Schema = ScalarSchema(SchemaType.STRING)

private val stringFormat: StringFormat<String> =
    Format(
        codec = Codec(decoder = Decoder { value -> DecodeResult.Success(value) }, encoder = Encoder { value -> value }),
        schema = stringSchema
    )

private val throwingStringFormat: StringFormat<String> =
    Format(
        codec = Codec(decoder = Decoder { error("decoder exploded") }, encoder = Encoder { value -> value }),
        schema = stringSchema
    )

private val stringsFormat: Format<List<String>, List<String>> =
    Format(
        codec = Codec(decoder = Decoder { value -> DecodeResult.Success(value) }, encoder = Encoder { value -> value }),
        schema = ArraySchema(stringSchema)
    )

private val bytesFormat: ByteArrayFormat<String> =
    Format(
        codec =
            Codec(
                decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                encoder = Encoder(String::encodeToByteArray)
            ),
        schema = stringSchema
    )

private val failingBytesFormat: ByteArrayFormat<String> =
    Format(
        codec =
            Codec(
                decoder = Decoder { DecodeResult.Failure(DecodeError("invalid body")) },
                encoder = Encoder(String::encodeToByteArray)
            ),
        schema = stringSchema
    )
