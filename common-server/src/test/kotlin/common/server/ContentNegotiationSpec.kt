package dev.akif.tapik.common.server

import dev.akif.tapik.MediaType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class ContentNegotiationSpec :
    FunSpec({
        val json = MediaType("application/json")
        val xml = MediaType("application/xml")

        context("vary") {
            test("require Accept in Vary unless it is already listed or Vary is a wildcard") {
                needsVaryAccept(emptyList()) shouldBe true
                needsVaryAccept(listOf("Origin")) shouldBe true
                needsVaryAccept(listOf("Accept-Encoding, Origin")) shouldBe true
                needsVaryAccept(listOf("Origin", " accept ")) shouldBe false
                needsVaryAccept(listOf("Origin, ACCEPT")) shouldBe false
                needsVaryAccept(listOf("*")) shouldBe false
                needsVaryAccept(listOf("Origin , * ")) shouldBe false
            }
        }

        context("response selection") {
            test("select by quality then specificity then declaration order") {
                selectResponseMediaType("application/json;q=0.5, application/xml;q=0.9", listOf(json, xml)) shouldBe xml
                selectResponseMediaType("application/*;q=0.8, application/json;q=0.8", listOf(xml, json)) shouldBe json
                selectResponseMediaType("application/*", listOf(json, xml)) shouldBe json
            }

            test("let the most specific quality zero range exclude a representation") {
                selectResponseMediaType("application/json;q=0, */*;q=1", listOf(json)) shouldBe null
                selectResponseMediaType("application/json;q=0, */*;q=1", listOf(json, xml)) shouldBe xml
            }

            test("match wildcards and media type parameters") {
                val profiledJson = MediaType("application/json;profile=v2")

                selectResponseMediaType("application/*", listOf(profiledJson)) shouldBe profiledJson
                selectResponseMediaType("application/json;profile=v2", listOf(profiledJson)) shouldBe profiledJson
                selectResponseMediaType("application/json;profile=v1", listOf(profiledJson)) shouldBe null
            }

            test("handle missing invalid and empty accept values") {
                selectResponseMediaType(null, listOf(json, xml)) shouldBe json
                selectResponseMediaType("   ", listOf(json, xml)) shouldBe json
                selectResponseMediaType("not a media type", listOf(json, xml)) shouldBe null
                selectResponseMediaType("application/json", emptyList()) shouldBe null
                selectResponseMediaType(null, emptyList()) shouldBe null
            }

            test("match parameter names and charset values case-insensitively") {
                val plain = MediaType("text/plain;charset=utf-8")
                listOf("text/plain;charset=UTF-8", "TEXT/PLAIN;CHARSET=\"UTF-8\"").forEach { accept ->
                    selectResponseMediaType(accept, listOf(plain)) shouldBe plain
                }
                selectResponseMediaType("text/plain;charset=iso-8859-1", listOf(plain)) shouldBe null
                selectResponseMediaType("text/plain;charset=UTF-8", listOf(MediaType.PlainText)) shouldBe null
                val profiled = MediaType("application/json;profile=Book")
                selectResponseMediaType("application/json;PROFILE=Book", listOf(profiled)) shouldBe profiled
            }

            test("match quoted tokens and escaped parameter values without folding opaque case") {
                val profiled = MediaType("application/json;profile=Book")
                listOf("application/json;profile=\"Book\"", "application/json;profile=\"Bo\\ok\"").forEach { accept ->
                    selectResponseMediaType(accept, listOf(profiled)) shouldBe profiled
                }
                selectResponseMediaType("application/json;profile=\"book\"", listOf(profiled)) shouldBe null
                selectResponseMediaType("application/json;profile='Book'", listOf(profiled)) shouldBe null
                val boundary = MediaType("multipart/mixed;boundary=\"a;b\"")
                selectResponseMediaType("multipart/mixed;boundary=\"a\\;b\"", listOf(boundary)) shouldBe boundary
                selectResponseMediaType("multipart/mixed;boundary=\"A;b\"", listOf(boundary)) shouldBe null
            }

            test("retain parameter specificity and zero exclusions after semantic matching") {
                val plain = MediaType("text/plain;charset=utf-8")
                selectResponseMediaType("text/plain;CHARSET=\"UTF-8\";Q=0, text/*;q=1", listOf(plain)) shouldBe null
                selectResponseMediaType(
                    "text/plain;CHARSET=\"UTF-8\";q=0.2, text/plain;q=1, application/json;q=0.5",
                    listOf(plain, json)
                ) shouldBe json
                val profiled = MediaType("application/json;profile=v2")
                selectResponseMediaType(
                    "application/json;PROFILE=\"v2\";q=0.5, application/json;q=0.5",
                    listOf(json, profiled)
                ) shouldBe profiled
            }

            test("do not count uppercase quality as a representation parameter or a specificity advantage") {
                selectResponseMediaType("application/json;Q=0.5, application/xml;q=0.5", listOf(xml, json)) shouldBe xml
                val accept = "application/json;Q=0.9, application/xml;q=0.5"
                selectResponseMediaType(accept, listOf(xml, json)) shouldBe json
                val plain = MediaType("text/plain;charset=utf-8")
                val profiled = MediaType("text/plain;charset=utf-8;profile=v2")
                selectResponseMediaType("text/plain;CHARSET=\"UTF-8\";Q=0.5", listOf(profiled, plain)) shouldBe profiled
            }

            test("reject invalid quality values regardless of parameter name case") {
                listOf("q", "Q").forEach { name ->
                    listOf("invalid", "-0.1", "1.1", "NaN", "Infinity").forEach { value ->
                        selectResponseMediaType("application/json;$name=$value", listOf(json)) shouldBe null
                    }
                }
            }

            test("accept quoted quality values") {
                selectResponseMediaType("application/json;q=\"0.2\", application/xml;q=0.1", listOf(xml, json)) shouldBe
                    json
            }

            test("treat a lone asterisk as any media type") {
                selectResponseMediaType("*", listOf(json, xml)) shouldBe json
                selectResponseMediaType("*;q=0.1, application/xml", listOf(json, xml)) shouldBe xml
            }

            test("reject a wildcard type with a concrete subtype") {
                selectResponseMediaType("*/json", listOf(json)) shouldBe null
            }

            test("match suffix wildcards against the suffix and suffixed subtypes") {
                val problem = MediaType.ProblemJson
                selectResponseMediaType("application/*+json", listOf(xml, problem)) shouldBe problem
                selectResponseMediaType("application/*+json", listOf(xml, json)) shouldBe json
                selectResponseMediaType("application/*+json", listOf(xml)) shouldBe null
            }

            test("let a suffix wildcard outrank any media type") {
                val problem = MediaType.ProblemJson
                selectResponseMediaType("application/*+json;q=0.5, */*;q=0.9", listOf(problem, xml)) shouldBe xml
                selectResponseMediaType("application/*+json;q=0, */*", listOf(problem, xml)) shouldBe xml
                selectResponseMediaType("application/*+json;q=0, */*", listOf(problem)) shouldBe null
            }

            test("ignore empty elements and split only outside quoted strings") {
                selectResponseMediaType(" , application/xml ,, ", listOf(json, xml)) shouldBe xml
                val quoted = MediaType("application/json;profile=\"a,b\"")
                selectResponseMediaType("application/json;profile=\"a,b\"", listOf(json, quoted)) shouldBe quoted
                val escaped = MediaType("application/json;profile=\"a\\\",b\"")
                selectResponseMediaType("application/json;profile=\"a\\\",b\"", listOf(json, escaped)) shouldBe escaped
            }

            test("allow whitespace around separators and parameter assignments") {
                val accept = "\tapplication/json ; q = 0.5 ;; , application/xml;q=0.4"
                selectResponseMediaType(accept, listOf(xml, json)) shouldBe json
            }

            test("reject a whole accept header when one element is invalid") {
                listOf(
                    "application/json, application/",
                    "application/json, application/xml;profile",
                    "application/json, application/xml;profile=",
                    "application/json, application/xml;=x",
                    "application/json, application/xml;a=1;A=2",
                    "application/json, application/x@ml",
                    "application/json, application/xml extra",
                    "application/json, /xml",
                    "application/json, text/plain;charset=no-such-charset",
                    "application/json, text/plain;charset=\"\"",
                    "application/json, application/xml;profile=\"open"
                ).forEach { accept ->
                    selectResponseMediaType(accept, listOf(json)) shouldBe null
                }
            }

            test("never select a representation whose charset the JVM does not support") {
                val unsupported = MediaType("text/plain;charset=x-tapik-unsupported")
                val plain = MediaType.PlainText
                selectResponseMediaType("text/plain", listOf(unsupported, plain)) shouldBe plain
                selectResponseMediaType(null, listOf(unsupported, plain)) shouldBe unsupported
            }

            test("treat single quotes as ordinary token characters") {
                selectResponseMediaType("application/json;q='0.5'", listOf(json)) shouldBe null
                selectResponseMediaType("text/plain;charset='utf-8', application/json", listOf(json)) shouldBe null
            }
        }

        context("request media-type matching") {
            test("match compatible content types ignoring parameters") {
                matchesRequestMediaType("application/json", json) shouldBe true
                matchesRequestMediaType("Application/JSON; charset=UTF-8", json) shouldBe true
                matchesRequestMediaType("application/json", MediaType("application/json;profile=v2")) shouldBe true
                matchesRequestMediaType("application/xml", json) shouldBe false
            }

            test("match wildcard and suffix content types") {
                matchesRequestMediaType("*/*", json) shouldBe true
                matchesRequestMediaType("application/*", json) shouldBe true
                matchesRequestMediaType("application/*+json", json) shouldBe true
                matchesRequestMediaType("application/*+json", MediaType.ProblemJson) shouldBe true
                matchesRequestMediaType("application/problem+json", json) shouldBe false
                matchesRequestMediaType("application/problem+json", MediaType("application/vnd+json")) shouldBe false
            }

            test("reject missing invalid and unsupported-charset content types") {
                matchesRequestMediaType(null, json) shouldBe false
                matchesRequestMediaType("", json) shouldBe false
                matchesRequestMediaType("application/json, application/xml", json) shouldBe false
                matchesRequestMediaType("application/json;charset=no-such-charset", json) shouldBe false
                matchesRequestMediaType("application/json;q=2", json) shouldBe false
            }
        }
    })
