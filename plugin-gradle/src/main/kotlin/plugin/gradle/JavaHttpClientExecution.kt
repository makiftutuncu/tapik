package dev.akif.tapik.plugin.gradle

import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import javax.inject.Inject

/**
 * Typed configuration for one Java HttpClient generation execution.
 *
 * Generated files go to a base package followed by the lowercased API name. The base is [packageName] when set and
 * the API's own package otherwise. The client interface suffix defaults to `Client`.
 *
 * @param name unique execution name in the Gradle project.
 */
abstract class JavaHttpClientExecution
    @Inject
    constructor(
        name: String
    ) : TapikExecution(name, "java-httpclient") {
        /** Base package for generated client declarations; unset uses each API's own package. */
        @get:Input
        @get:Optional
        abstract val packageName: Property<String>

        /** Suffix for generated client interface names. */
        @get:Input
        @get:Optional
        abstract val clientSuffix: Property<String>

        /** Sets the generated [packageName]. */
        fun packageName(packageName: String) = this.packageName.set(packageName)

        /** Sets the generated [clientSuffix]. */
        fun clientSuffix(clientSuffix: String) = this.clientSuffix.set(clientSuffix)
    }
