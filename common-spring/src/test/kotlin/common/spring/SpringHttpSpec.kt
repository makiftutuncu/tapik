package dev.akif.tapik.common.spring

import dev.akif.tapik.MediaType
import dev.akif.tapik.Method
import dev.akif.tapik.Status
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.springframework.http.HttpHeaders

class SpringHttpSpec :
    FunSpec({
        test("round-trip every tapik HTTP method") {
            Method.entries.forEach { method ->
                method.toHttpMethod().toMethod() shouldBe method
            }
        }

        test("round-trip named and custom tapik statuses") {
            listOf(
                Status.Continue,
                Status.Accepted,
                Status.PermanentRedirect,
                Status.UnprocessableContent,
                Status.NetworkAuthenticationRequired,
                Status(299),
                Status(599)
            ).forEach { status -> status.toHttpStatusCode().toStatus() shouldBe status }
        }

        test("round-trip complete media types") {
            val mediaType = MediaType("application/problem+json;charset=UTF-8")

            mediaType.toSpringMediaType().toMediaType() shouldBe mediaType
        }

        test("parse normalized API media types without deferred syntax failures") {
            listOf(
                "Text/Plain ; Charset=\"UTF-8\"",
                "application/json;profile=\"bo\\ok\"",
                "multipart/mixed;boundary=\"a;b\"",
                "application/vnd.tapik+json; ;version=1;;"
            ).forEach { input ->
                val mediaType = MediaType(input)
                mediaType.toSpringMediaType().toMediaType() shouldBe mediaType
            }
        }

        test("copy all Spring header values") {
            val headers = HttpHeaders()
            headers.addAll("X-Trace", listOf("first", "second"))

            headers.toTapikHeaders() shouldContainExactly
                mapOf("X-Trace" to listOf("first", "second"))
        }
    })
