package dev.akif.tapik.plugin.gradle

import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import javax.inject.Inject

/**
 * Typed configuration for one Spring WebFlux generation execution.
 *
 * Generated files go to a base package followed by the lowercased API name. The base is [packageName] when set and
 * the API's own package otherwise. The server interface suffix defaults to `Server`, the controller suffix to
 * `GeneratedController`, and generated handlers are `suspend` functions unless [coroutines] is set to `false`.
 *
 * @param name unique execution name in the Gradle project.
 */
abstract class SpringWebFluxExecution
    @Inject
    constructor(
        name: String
    ) : TapikExecution(name, "spring-webflux") {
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

        /**
         * Whether generated handlers and mappings are `suspend` functions; `false` uses `Mono` instead.
         *
         * Unset uses the target default, `true`.
         */
        @get:Input
        @get:Optional
        abstract val coroutines: Property<Boolean>

        /** Sets the generated [packageName]. */
        fun packageName(packageName: String) = this.packageName.set(packageName)

        /** Sets the generated [serverSuffix]. */
        fun serverSuffix(serverSuffix: String) = this.serverSuffix.set(serverSuffix)

        /** Sets the generated [controllerSuffix]. */
        fun controllerSuffix(controllerSuffix: String) = this.controllerSuffix.set(controllerSuffix)

        /** Sets whether generated handlers use [coroutines]. */
        fun coroutines(coroutines: Boolean) = this.coroutines.set(coroutines)
    }
