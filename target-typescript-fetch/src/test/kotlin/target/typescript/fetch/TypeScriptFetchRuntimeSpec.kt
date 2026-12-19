package dev.akif.tapik.target.typescript.fetch

import com.sun.net.httpserver.HttpServer
import dev.akif.tapik.test.fixtures.library.Books
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldContainAll
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class TypeScriptFetchRuntimeSpec :
    FunSpec({
        test("run generated clients with Node.js against an HTTP server").config(enabledIf = { nodeAvailable() }) {
            val directory = generatedProject()
            val requests = ConcurrentHashMap<String, RecordedRequest>()
            val server = scenarioServer(requests)
            try {
                val result = run(directory, "node", "--import", "./hooks.mjs", "scenarios.ts", server.baseUrl())
                withClue(result.output) { result.exitCode shouldBe 0 }
            } finally {
                server.stop(0)
            }

            requests.getValue("books-list").run {
                method shouldBe "GET"
                uri shouldBe "/api/v1/books?tenant=t%201&page=1&authorId=a%201&authorId=b%2F2"
                headers shouldContainAll
                    mapOf("x-request-id" to listOf("r1"), "authorization" to listOf("Bearer token"))
            }
            requests.getValue("books-get-not-found").uri shouldBe "/api/v1/books/x%20y?tenant=t%201"
            requests.getValue("books-create").run {
                method shouldBe "POST"
                headers shouldContainAll mapOf("content-type" to listOf("application/json"))
                body shouldBe """{"title":"New","authorIds":["a1"]}"""
            }
            requests.getValue("edges-search").run {
                uri shouldBe "/search/a/b%20c%2Fd?exact=false&tag=a&tag=b"
                headers shouldContainAll mapOf("x-mode" to listOf("FAST"), "x-version" to listOf("2"))
            }
            requests.getValue("edges-search-explicit").run {
                uri shouldBe "/search?exact=true"
                headers shouldContainAll mapOf("x-mode" to listOf("FAST"))
            }
            requests.getValue("edges-upload-alternative").run {
                method shouldBe "PUT"
                uri shouldBe "/items/7"
                headers shouldContainAll mapOf("content-type" to listOf("application/vnd.edge+json"))
                body shouldBe
                    """{"name":"item","mode":"FAST","labels":{"a":1},"figures":[{"type":"circle","radius":2}]}"""
            }
            requests.getValue("edges-upload-empty").run {
                headers shouldNotContainKey "content-type"
                body shouldBe ""
            }
            requests.getValue("edges-flags").method shouldBe "DELETE"
            requests.getValue("names-options").run {
                method shouldBe "GET"
                uri shouldBe "/files/a%20b/c"
            }
            requests.getValue("names-constructor").method shouldBe "POST"
            requests.keys shouldBe SCENARIOS.keys
        }

        test("type-check generated clients and their use with strict TypeScript settings").config(
            enabledIf = { typeScriptAvailable() }
        ) {
            val directory = generatedProject()
            listOf("bundler", "nodenext").forEach { resolution ->
                val module = if (resolution == "bundler") "esnext" else "nodenext"
                Files.writeString(directory.resolve("tsconfig.$resolution.json"), tsconfig(module, resolution))
                val result = run(directory, TSC.toString(), "-p", "tsconfig.$resolution.json")
                withClue("$resolution\n${result.output}") { result.exitCode shouldBe 0 }
            }
        }
    })

private data class RecordedRequest(
    val method: String,
    val uri: String,
    val headers: Map<String, List<String>>,
    val body: String
)

private data class Reply(
    val status: Int,
    val headers: Map<String, String> = emptyMap(),
    val body: String = ""
)

private val json = mapOf("Content-Type" to "application/json; charset=utf-8")

private val SCENARIOS: Map<String, Reply> =
    mapOf(
        "books-list" to Reply(200, json, """[{"id":"b1","title":"Kotlin","authors":[{"id":"a1","name":"Ada"}]}]"""),
        "books-get-not-found" to Reply(404),
        "books-create" to
            Reply(201, json + ("Location" to "/books/b2"), """{"id":"b2","title":"New","authors":[]}"""),
        "books-create-without-location" to Reply(201, json, """{"id":"b2","title":"New","authors":[]}"""),
        "books-get-unexpected-status" to Reply(500),
        "books-get-unexpected-media-type" to Reply(200, mapOf("Content-Type" to "text/html"), "<p>no</p>"),
        "edges-search" to Reply(200, mapOf("Content-Type" to "text/plain", "X-Count" to "3"), "found"),
        "edges-search-explicit" to
            Reply(200, mapOf("Content-Type" to "text/plain", "X-Count" to "0", "X-Trace" to "t-1", "X-Mode" to "FAST")),
        "edges-search-conflict" to
            Reply(409, mapOf("Content-Type" to "application/problem+json"), """{"title":"Busy","status":409}"""),
        "edges-search-server-error" to Reply(503),
        "edges-search-invalid-header" to Reply(200, mapOf("Content-Type" to "text/plain", "X-Count" to "many"), "x"),
        "edges-search-fractional-header" to
            Reply(200, mapOf("Content-Type" to "text/plain", "X-Count" to "3.5"), "x"),
        "edges-upload-alternative" to Reply(200, mapOf("Content-Type" to "text/plain"), "42"),
        "edges-upload-empty" to Reply(200),
        "edges-upload-accepted" to Reply(202, mapOf("X-Async" to "true")),
        "edges-upload-wrong-fixed-header" to Reply(202, mapOf("X-Async" to "false")),
        "edges-ping" to Reply(204),
        "edges-flags" to Reply(200, mapOf("Content-Type" to "text/plain"), "true"),
        "names-options" to Reply(200, mapOf("Content-Type" to "text/plain"), "12"),
        "names-options-fractional" to Reply(200, mapOf("Content-Type" to "text/plain"), "2.5"),
        "names-constructor" to Reply(204)
    )

private fun scenarioServer(requests: MutableMap<String, RecordedRequest>): HttpServer =
    HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            exchange.use {
                val headers =
                    exchange.requestHeaders.entries.associate { (name, values) -> name.lowercase() to values.toList() }
                val name = headers["x-scenario"]?.singleOrNull()
                val body = exchange.requestBody.readAllBytes().decodeToString()
                val reply = SCENARIOS[name] ?: Reply(418)
                if (name != null) {
                    requests[name] =
                        RecordedRequest(
                            exchange.requestMethod,
                            exchange.requestURI.rawPath +
                                (exchange.requestURI.rawQuery?.let { "?$it" } ?: ""),
                            headers,
                            body
                        )
                }
                reply.headers.forEach { (header, value) -> exchange.responseHeaders.add(header, value) }
                val bytes = reply.body.encodeToByteArray()
                val length = if (reply.status == 204 || bytes.isEmpty()) -1L else bytes.size.toLong()
                exchange.sendResponseHeaders(reply.status, length)
                if (length > 0) exchange.responseBody.write(bytes)
            }
        }
        start()
    }

private fun HttpServer.baseUrl(): String = "http://127.0.0.1:${address.port}"

private fun generatedProject(): Path {
    val directory = Files.createTempDirectory("tapik-typescript-fetch")
    generate(Books, TsEdges).writeTo(directory.resolve("generated"))
    generate(TsNames).writeTo(directory.resolve("generated-names"))
    listOf("hooks.mjs", "scenarios.ts", "typed-use.ts").forEach { name ->
        val resource = requireNotNull(TypeScriptFetchRuntimeSpec::class.java.getResource("/typescript-runtime/$name"))
        Files.writeString(directory.resolve(name), resource.readText())
    }
    Files.writeString(directory.resolve("package.json"), """{ "type": "module" }""")
    return directory
}

private fun tsconfig(
    module: String,
    resolution: String
): String =
    """
    {
      "compilerOptions": {
        "target": "es2022",
        "module": "$module",
        "moduleResolution": "$resolution",
        "lib": ["es2022", "dom"],
        "types": [],
        "strict": true,
        "noEmit": true,
        "noUnusedLocals": true,
        "noUnusedParameters": true,
        "exactOptionalPropertyTypes": true,
        "noUncheckedIndexedAccess": true,
        "noImplicitReturns": true,
        "noImplicitOverride": true,
        "noPropertyAccessFromIndexSignature": true,
        "verbatimModuleSyntax": true,
        "erasableSyntaxOnly": true,
        "isolatedModules": true
      },
      "files": ["generated/index.ts", "generated-names/index.ts", "typed-use.ts"]
    }
    """.trimIndent()

private data class ProcessResult(
    val exitCode: Int,
    val output: String
)

/**
 * Runs [command] in [directory] with its output redirected to a file, so a process that never closes its output
 * cannot block the timed wait, and terminates it when [timeout] elapses.
 */
private fun run(
    directory: Path,
    vararg command: String,
    timeout: Duration = 2.minutes
): ProcessResult {
    val log = Files.createTempFile("tapik-typescript-fetch", ".log")
    try {
        val process =
            ProcessBuilder(*command)
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start()
        if (!process.waitFor(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
            process.destroyForcibly().waitFor()
            error("${command.first()} did not finish within $timeout\n${Files.readString(log)}")
        }
        return ProcessResult(process.exitValue(), Files.readString(log))
    } finally {
        Files.deleteIfExists(log)
    }
}

private val TSC: Path = Path.of("..", "node_modules", ".bin", "tsc").toAbsolutePath().normalize()

/** Whether Node.js can run TypeScript directly: it strips types and supports synchronous module hooks. */
private fun nodeAvailable(): Boolean =
    requiredWhenRequested("Node.js 22.18 or newer") {
        commandSucceeds(
            "node",
            "--input-type=module",
            "-e",
            "import m from 'node:module'; " +
                "process.exit(process.features.typescript && typeof m.registerHooks === 'function' ? 0 : 1)"
        )
    }

/** Whether TypeScript is installed in the repository's `node_modules` by `npm ci`. */
private fun typeScriptAvailable(): Boolean =
    requiredWhenRequested("TypeScript in node_modules") {
        Files.isExecutable(TSC)
    }

/**
 * Runs a check when [tool] is available and skips it otherwise, unless `TAPIK_REQUIRE_TYPESCRIPT` is `true`, as in the
 * main CI build, where a missing tool fails instead of silently skipping.
 */
private fun requiredWhenRequested(
    tool: String,
    available: () -> Boolean
): Boolean {
    val present = available()
    check(present || System.getenv("TAPIK_REQUIRE_TYPESCRIPT") != "true") {
        "$tool is required because TAPIK_REQUIRE_TYPESCRIPT is true"
    }
    return present
}

private fun commandSucceeds(vararg command: String): Boolean =
    runCatching {
        val process =
            ProcessBuilder(*command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start()
        if (process.waitFor(30, TimeUnit.SECONDS)) {
            process.exitValue() == 0
        } else {
            process.destroyForcibly()
            false
        }
    }.getOrDefault(false)
