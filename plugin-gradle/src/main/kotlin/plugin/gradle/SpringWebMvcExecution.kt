package dev.akif.tapik.plugin.gradle

import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import javax.inject.Inject

/**
 * Typed configuration for one Spring WebMVC generation execution.
 *
 * Generated files go to a base package followed by the lowercased API name. The base is [packageName] when set and
 * the API's own package otherwise. The server interface suffix defaults to
 * `Server`, and the controller suffix to `GeneratedController`.
 *
 * @param name unique execution name in the Gradle project.
 */
abstract class SpringWebMvcExecution
    @Inject
    constructor(
        name: String
    ) : TapikExecution(name, "spring-webmvc") {
        /** Base package for generated server declarations; unset uses each API's own package. */
        @get:Input
        @get:Optional
        abstract val packageName: Property<String>

        /** Suffix for generated server interface names. */
        @get:Input
        @get:Optional
        abstract val serverSuffix: Property<String>

        /** Suffix for generated Spring controller names. */
        @get:Input
        @get:Optional
        abstract val controllerSuffix: Property<String>

        /** Sets the generated [packageName]. */
        fun packageName(packageName: String) = this.packageName.set(packageName)

        /** Sets the generated [serverSuffix]. */
        fun serverSuffix(serverSuffix: String) = this.serverSuffix.set(serverSuffix)

        /** Sets the generated [controllerSuffix]. */
        fun controllerSuffix(controllerSuffix: String) = this.controllerSuffix.set(controllerSuffix)
    }
