package dev.akif.tapik.plugin.gradle

import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import javax.inject.Inject

/**
 * Typed configuration for one Ktor server generation execution.
 *
 * The package prefix defaults to `dev.akif.tapik.generated`, the handler interface suffix to `Server`, and the route
 * installer suffix to `Routes`.
 *
 * @param name unique execution name in the Gradle project.
 */
abstract class KtorServerExecution
    @Inject
    constructor(
        name: String
    ) : TapikExecution(name, "ktor-server") {
        /** Package prefix for generated server declarations. */
        @get:Input
        @get:Optional
        abstract val packageName: Property<String>

        /** Suffix for generated handler interface names. */
        @get:Input
        @get:Optional
        abstract val serverSuffix: Property<String>

        /** Suffix for generated `Route` extension functions that install the routes. */
        @get:Input
        @get:Optional
        abstract val routesSuffix: Property<String>

        /** Sets the generated [packageName]. */
        fun packageName(packageName: String) = this.packageName.set(packageName)

        /** Sets the generated [serverSuffix]. */
        fun serverSuffix(serverSuffix: String) = this.serverSuffix.set(serverSuffix)

        /** Sets the generated [routesSuffix]. */
        fun routesSuffix(routesSuffix: String) = this.routesSuffix.set(routesSuffix)
    }
