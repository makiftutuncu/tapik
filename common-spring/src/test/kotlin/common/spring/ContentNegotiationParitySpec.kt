package dev.akif.tapik.common.spring

import dev.akif.tapik.MediaType
import dev.akif.tapik.common.server.matchesRequestMediaType
import dev.akif.tapik.common.server.selectResponseMediaType
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import dev.akif.tapik.common.spring.selectResponseMediaType as deprecatedSelectResponseMediaType

/**
 * Verifies that moving negotiation to `tapik-common-server` preserves the behavior of the earlier Spring-parser
 * implementation, apart from the deliberate differences listed in the specification.
 */
class ContentNegotiationParitySpec :
    FunSpec({
        test("select the same response media type as the Spring-based implementation") {
            val headers = ELEMENTS + ELEMENTS.flatMap { first -> ELEMENTS.map { second -> "$first, $second" } }
            headers.forEach { accept ->
                OFFERED.forEach { offered ->
                    withClue("Accept: $accept, offered: $offered") {
                        selectResponseMediaType(accept, offered) shouldBe springSelectResponseMediaType(accept, offered)
                    }
                }
            }
        }

        test("match request content types like the Spring-based implementation") {
            val contentTypes = ELEMENTS + listOf("", "  ", " application/json ", "application/json, application/xml")
            contentTypes.forEach { contentType ->
                DECLARED.forEach { declared ->
                    withClue("Content-Type: $contentType, declared: $declared") {
                        matchesRequestMediaType(contentType, declared) shouldBe
                            springMatchesRequestMediaType(contentType, declared)
                    }
                }
            }
        }

        test("differ from Spring only in the documented edge cases") {
            val json = MediaType.Json
            listOf(
                "application/json;q='0.5'",
                "text/plain;charset='utf-8', application/json",
                "application/xml;profile='a@b', application/json"
            ).forEach { accept ->
                withClue(accept) {
                    selectResponseMediaType(accept, listOf(json)) shouldBe null
                    springSelectResponseMediaType(accept, listOf(json)) shouldNotBe null
                }
            }
        }

        test("keep the deprecated Spring entry point delegating to the shared implementation") {
            @Suppress("DEPRECATION")
            ELEMENTS.forEach { accept ->
                OFFERED.forEach { offered ->
                    deprecatedSelectResponseMediaType(accept, offered) shouldBe
                        selectResponseMediaType(accept, offered)
                }
            }
        }
    })

private val ELEMENTS: List<String> =
    listOf(
        "application/json",
        "application/xml",
        "application/*",
        "*/*",
        "*",
        "*;q=0.2",
        "text/*",
        "text/plain",
        "text/plain;charset=utf-8",
        "text/plain;charset=UTF-8",
        "TEXT/PLAIN;CHARSET=\"utf-8\"",
        "text/plain;charset=iso-8859-1",
        "application/json;q=0",
        "application/json;q=0.5",
        "application/json;Q=0.9",
        "application/xml;q=1",
        "*/*;q=0.1",
        "application/*;q=0",
        "application/*+json",
        "application/*+json;q=0.3",
        "application/*+xml",
        "application/problem+json",
        "application/json;profile=v2",
        "application/json;profile=\"v2\"",
        "application/json;PROFILE=V2",
        "application/json;profile=\"a,b\"",
        "multipart/mixed;boundary=\"a\\;b\"",
        "application/json ; q = 0.4",
        "\tapplication/xml\t;q=0.7",
        "application/json;q=\"0.2\"",
        "application/json;q=1e-1",
        "application/json;q=1.1",
        "application/json;q=abc",
        "application/json;q=NaN",
        "*/json",
        "application/x@ml",
        "application/xml;profile",
        "application/xml;a=1;A=2",
        "text/plain;charset=no-such-charset",
        "text/plain;charset=\"\"",
        "application/json;profile=\"open",
        "application",
        "/xml",
        "application/json;;",
        "application/"
    )

private val OFFERED: List<List<MediaType>> =
    run {
        val json = MediaType.Json
        val xml = MediaType.Xml
        val plain = MediaType.PlainText
        val plainUtf8 = MediaType("text/plain;charset=utf-8")
        val profiled = MediaType("application/json;profile=v2")
        listOf(
            listOf(json),
            listOf(json, xml),
            listOf(xml, json),
            listOf(plainUtf8),
            listOf(plain, plainUtf8),
            listOf(MediaType.ProblemJson, json),
            listOf(profiled, json),
            listOf(json, profiled),
            listOf(MediaType("application/json;profile=\"a,b\"")),
            listOf(MediaType("multipart/mixed;boundary=\"a;b\"")),
            listOf(MediaType("text/plain;charset=x-tapik-unsupported"), plain),
            listOf(MediaType.XhtmlXml, xml)
        )
    }

private val DECLARED: List<MediaType> =
    listOf(
        MediaType.Json,
        MediaType.Xml,
        MediaType.PlainText,
        MediaType("text/plain;charset=utf-8"),
        MediaType.ProblemJson,
        MediaType("application/json;profile=v2"),
        MediaType("text/plain;charset=x-tapik-unsupported")
    )
