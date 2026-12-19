package dev.akif.tapik.target.typescript.fetch

import dev.akif.tapik.Body
import dev.akif.tapik.BodyInput
import dev.akif.tapik.Method
import dev.akif.tapik.common.plugin.*
import dev.akif.tapik.id

/**
 * Generates TypeScript ES modules with fetch-based clients for the selected tapik APIs.
 *
 * One execution produces `models.ts`, one file per API, `runtime.ts`, and an `index.ts` barrel, all as
 * [ArtifactKind.EXTERNAL] artifacts meant to be compiled by a frontend project. The target has no options.
 */
object TypeScriptFetchTarget : GenerationTarget {
    override val id: String = "typescript-fetch"

    /**
     * Generates TypeScript sources for every API in [request].
     *
     * @param request selected APIs and host-neutral target configuration.
     * @return generated TypeScript artifacts: models, API files in API order, runtime, and the index barrel.
     * @throws IllegalArgumentException when configuration, an API name, or an endpoint shape is unsupported, or when
     * generated names collide.
     * @throws CompiledApiInspectionException when an endpoint's compiled Kotlin type cannot be read.
     */
    override fun generate(request: GenerationRequest): GenerationResult {
        require(request.configuration.values.isEmpty()) {
            "Unknown $TARGET_NAME target configuration: ${request.configuration.values.keys.sorted().joinToString()}"
        }
        val models = TypeScriptModels()
        val files = linkedMapOf<String, String>()
        val apiNames = mutableListOf<Pair<String, TypeScriptApiNames>>()
        request.apis.forEach { api ->
            val compiled = CompiledApiReader.read(api)
            compiled.endpoints.forEach(::validateTypeScriptFetchRequest)
            val simpleName = api.javaClass.simpleName
            val module = simpleName.typeScriptIdentifier().lowercase()
            require(module !in RESERVED_MODULES && module !in files) {
                "$TARGET_NAME cannot generate '$module.ts' for API ${api.apiId}: the file name is already used"
            }
            val generator = TypeScriptFetchGenerator(compiled, models)
            files[module] = generator.source()
            apiNames += module to generator.names
        }
        models.requireResolvedReferences()
        requireUniqueExports(models.names, apiNames.flatMap { (_, names) -> names.exported })
        val index =
            buildString {
                appendLine(GENERATED_HEADER)
                appendLine()
                appendLine("export type * from \"./models.js\";")
                apiNames.forEach { (module, _) -> appendLine("export type * from \"./$module.js\";") }
                apiNames.forEach { (module, names) ->
                    appendLine("export { ${names.clientClass} } from \"./$module.js\";")
                }
                appendLine("export { UnexpectedResponseError } from \"./runtime.js\";")
                appendLine("export type { FetchClientOptions } from \"./runtime.js\";")
            }
        val artifacts =
            buildList {
                add(artifact("models.ts", models.source()))
                files.forEach { (module, source) -> add(artifact("$module.ts", source)) }
                add(artifact("runtime.ts", runtimeSource()))
                add(artifact("index.ts", index))
            }
        return GenerationResult(artifacts)
    }
}

private fun artifact(
    path: String,
    content: String
): GeneratedArtifact =
    GeneratedArtifact(
        relativePath = path,
        mediaType = "text/x-typescript",
        kind = ArtifactKind.EXTERNAL,
        content = content
    )

private fun runtimeSource(): String =
    requireNotNull(TypeScriptFetchTarget::class.java.getResource("runtime.ts")) {
        "$TARGET_NAME runtime resource is missing"
    }.readText()

private fun requireUniqueExports(
    models: Set<String>,
    apis: List<String>
) {
    val all = models.toList() + apis + RUNTIME_EXPORTS
    val duplicates =
        all
            .groupingBy { it }
            .eachCount()
            .filterValues { count -> count > 1 }
            .keys
    require(duplicates.isEmpty()) {
        "$TARGET_NAME generated names must be unique across models, APIs, and the runtime, but " +
            "${duplicates.joinToString()} ${if (duplicates.size == 1) "is" else "are"} declared more than once"
    }
}

private fun validateTypeScriptFetchRequest(endpoint: CompiledEndpoint) {
    val value = endpoint.value
    require(value.method != Method.CONNECT && value.method != Method.TRACE) {
        "${value.id} uses ${value.method.name}, which fetch refuses to send"
    }
    val hasBody = (value.input as? BodyInput<*>)?.bodies?.values?.any { body -> body is Body<*> } == true
    require(!hasBody || (value.method != Method.GET && value.method != Method.HEAD)) {
        "${value.id} sends a request body with ${value.method.name}, which fetch refuses to send"
    }
    value.headers.values.forEach { header ->
        require(!hasBody || !header.name.equals("Content-Type", ignoreCase = true)) {
            "${value.id} declares request header Content-Type, which is derived from its request body representation"
        }
    }
}

/** Human-readable target name used in diagnostics. */
internal const val TARGET_NAME: String = "TypeScript fetch"

private val RESERVED_MODULES: Set<String> = setOf("models", "runtime", "index")

private val RUNTIME_EXPORTS: List<String> = listOf("FetchClientOptions", "UnexpectedResponseError")
