package dev.akif.tapik.plugin.gradle

import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import javax.inject.Inject

/** Serialization format for generated OpenAPI documents. */
enum class OpenApiFormat {
    /** YAML output. */
    YAML,

    /** JSON output. */
    JSON
}

/** Naming policy for generated OpenAPI components. */
enum class OpenApiComponentNaming {
    /** Use simple type names. */
    SIMPLE,

    /** Use qualified type names. */
    QUALIFIED
}

/**
 * Typed configuration for one OpenAPI generation execution.
 *
 * A non-blank [version] is required. YAML output, pretty printing, and simple component names are the defaults. Without
 * a custom [output], YAML uses `{api}.openapi.yml` and JSON uses `{api}.openapi.json`.
 *
 * @param name unique execution name in the Gradle project.
 */
abstract class OpenApiExecution
    @Inject
    constructor(
        name: String
    ) : TapikExecution(name, "openapi") {
        /** Version written into the generated OpenAPI document. */
        @get:Input
        @get:Optional
        abstract val version: Property<String>

        /** OpenAPI serialization format. */
        @get:Input
        @get:Optional
        abstract val format: Property<OpenApiFormat>

        /** Whether generated OpenAPI is pretty-printed. */
        @get:Input
        @get:Optional
        abstract val pretty: Property<Boolean>

        /** OpenAPI component naming policy. */
        @get:Input
        @get:Optional
        abstract val componentNaming: Property<OpenApiComponentNaming>

        /** Optional output filename relative to tapik's documentation output directory. */
        @get:Input
        @get:Optional
        abstract val output: Property<String>

        /** Sets the OpenAPI document [version]. */
        fun version(version: String) = this.version.set(version)

        /** Sets the OpenAPI document [format]. */
        fun format(format: OpenApiFormat) = this.format.set(format)

        /** Sets whether generated OpenAPI is [pretty] printed. */
        fun pretty(pretty: Boolean) = this.pretty.set(pretty)

        /** Sets the OpenAPI [componentNaming] policy. */
        fun componentNaming(componentNaming: OpenApiComponentNaming) = this.componentNaming.set(componentNaming)

        /** Sets the relative OpenAPI output [filename]. */
        fun output(filename: String) = output.set(filename)

        internal override fun validateConfiguration() {
            super.validateConfiguration()
            require(version.isPresent && version.get().isNotBlank()) {
                "tapik execution '$name' for target '$targetId' requires a nonblank version"
            }
            require(!output.isPresent || output.get().isNotBlank()) {
                "tapik execution '$name' for target '$targetId' output must not be blank"
            }
        }
    }
