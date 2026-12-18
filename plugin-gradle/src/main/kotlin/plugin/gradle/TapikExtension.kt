package dev.akif.tapik.plugin.gradle

import org.gradle.api.Action
import org.gradle.api.NamedDomainObjectContainer
import org.gradle.api.file.Directory
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import javax.inject.Inject

/**
 * Type-safe, lazy configuration for tapik generation in a Kotlin/JVM Gradle project.
 *
 * Each target method registers one declaration-ordered execution behind the single `tapikGenerate` task. Target
 * methods that are not called do not run, and differently named executions may select the same target. Generation
 * requires an explicit [mode], while applying the plugin only for compiler-plugin activation does not.
 *
 * @param objects Gradle factory used to create execution configuration objects.
 */
abstract class TapikExtension
    @Inject
    constructor(
        private val objects: ObjectFactory
    ) {
        /**
         * Root directory beneath which tapik materializes `sources`, `resources`, and `documentation` subdirectories.
         *
         * The default is `build/generated/tapik`.
         */
        abstract val outputRoot: DirectoryProperty

        /** Explicit source of compiled APIs. */
        abstract val mode: Property<Mode>

        private val executions: NamedDomainObjectContainer<TapikExecution> =
            objects.domainObjectContainer(TapikExecution::class.java) { name ->
                error("Use a typed tapik target method to create execution '$name'")
            }

        internal val orderedExecutions: ListProperty<TapikExecution> =
            objects.listProperty(TapikExecution::class.java).convention(emptyList())

        /**
         * Selects the source of compiled APIs for generation.
         *
         * @param mode selected API source.
         * @throws IllegalArgumentException when a different mode was already selected.
         */
        fun mode(mode: Mode) = selectMode(mode)

        /**
         * Sets the generated artifact root to [directory].
         *
         * @param directory root directory for generated artifacts.
         */
        fun outputRoot(directory: Directory) = outputRoot.set(directory)

        /**
         * Sets the generated artifact root from a lazy [directory] provider.
         *
         * @param directory provider of the root directory for generated artifacts.
         */
        fun outputRoot(directory: Provider<Directory>) = outputRoot.set(directory)

        /**
         * Registers an OpenAPI execution named `openapi`.
         *
         * @param action configures the OpenAPI execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun openApi(action: Action<in OpenApiExecution>) = openApi("openapi", action)

        /**
         * Registers an OpenAPI execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the OpenAPI execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun openApi(
            name: String,
            action: Action<in OpenApiExecution>
        ) {
            register(name, objects.newInstance(OpenApiExecution::class.java, name), action)
        }

        /**
         * Registers a Spring RestClient execution named `spring-restclient`.
         *
         * @param action configures the Spring RestClient execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun springRestClient(action: Action<in SpringRestClientExecution>) =
            springRestClient("spring-restclient", action)

        /**
         * Registers a Spring RestClient execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the Spring RestClient execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun springRestClient(
            name: String,
            action: Action<in SpringRestClientExecution>
        ) {
            register(name, objects.newInstance(SpringRestClientExecution::class.java, name), action)
        }

        /**
         * Registers a Spring WebClient execution named `spring-webclient`.
         *
         * @param action configures the Spring WebClient execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun springWebClient(action: Action<in SpringWebClientExecution>) = springWebClient("spring-webclient", action)

        /**
         * Registers a Spring WebClient execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the Spring WebClient execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun springWebClient(
            name: String,
            action: Action<in SpringWebClientExecution>
        ) {
            register(name, objects.newInstance(SpringWebClientExecution::class.java, name), action)
        }

        /**
         * Registers a Spring WebMVC execution named `spring-webmvc`.
         *
         * @param action configures the Spring WebMVC execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun springWebMvc(action: Action<in SpringWebMvcExecution>) = springWebMvc("spring-webmvc", action)

        /**
         * Registers a Spring WebMVC execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the Spring WebMVC execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun springWebMvc(
            name: String,
            action: Action<in SpringWebMvcExecution>
        ) {
            register(name, objects.newInstance(SpringWebMvcExecution::class.java, name), action)
        }

        /**
         * Registers a Spring WebFlux execution named `spring-webflux`.
         *
         * @param action configures the Spring WebFlux execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun springWebFlux(action: Action<in SpringWebFluxExecution>) = springWebFlux("spring-webflux", action)

        /**
         * Registers a Spring WebFlux execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the Spring WebFlux execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun springWebFlux(
            name: String,
            action: Action<in SpringWebFluxExecution>
        ) {
            register(name, objects.newInstance(SpringWebFluxExecution::class.java, name), action)
        }

        /**
         * Registers a Ktor server execution named `ktor-server`.
         *
         * @param action configures the Ktor server execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun ktorServer(action: Action<in KtorServerExecution>) = ktorServer("ktor-server", action)

        /**
         * Registers a Ktor server execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the Ktor server execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun ktorServer(
            name: String,
            action: Action<in KtorServerExecution>
        ) {
            register(name, objects.newInstance(KtorServerExecution::class.java, name), action)
        }

        /**
         * Registers a Ktor client execution named `ktor-client`.
         *
         * @param action configures the Ktor client execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun ktorClient(action: Action<in KtorClientExecution>) = ktorClient("ktor-client", action)

        /**
         * Registers a Ktor client execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the Ktor client execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun ktorClient(
            name: String,
            action: Action<in KtorClientExecution>
        ) {
            register(name, objects.newInstance(KtorClientExecution::class.java, name), action)
        }

        /**
         * Registers a Java HttpClient execution named `java-httpclient`.
         *
         * @param action configures the Java HttpClient execution.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun javaHttpClient(action: Action<in JavaHttpClientExecution>) = javaHttpClient("java-httpclient", action)

        /**
         * Registers a Java HttpClient execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the Java HttpClient execution.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun javaHttpClient(
            name: String,
            action: Action<in JavaHttpClientExecution>
        ) {
            register(name, objects.newInstance(JavaHttpClientExecution::class.java, name), action)
        }

        /**
         * Registers a TypeScript fetch execution named `typescript-fetch`.
         *
         * @param action configures the TypeScript fetch execution, which must set its output directory.
         * @throws IllegalArgumentException when the execution name is blank or already registered.
         */
        fun typescriptFetch(action: Action<in TypeScriptFetchExecution>) = typescriptFetch("typescript-fetch", action)

        /**
         * Registers a TypeScript fetch execution named [name].
         *
         * @param name unique name used to identify this execution.
         * @param action configures the TypeScript fetch execution, which must set its output directory.
         * @throws IllegalArgumentException when [name] is blank or already registered.
         */
        fun typescriptFetch(
            name: String,
            action: Action<in TypeScriptFetchExecution>
        ) {
            register(name, objects.newInstance(TypeScriptFetchExecution::class.java, name), action)
        }

        /**
         * Registers a custom service-loaded [targetId] under the execution [name].
         *
         * @param name unique name used to identify this execution.
         * @param targetId ID of a generation target available through service loading.
         * @param action configures the target execution.
         * @throws IllegalArgumentException when [name] or [targetId] is blank, or [name] is already registered.
         */
        fun target(
            name: String,
            targetId: String,
            action: Action<in CustomTargetExecution>
        ) {
            require(targetId.isNotBlank()) { "tapik target IDs must not be blank" }
            register(name, objects.newInstance(CustomTargetExecution::class.java, name, targetId), action)
        }

        private fun selectMode(requested: Mode) {
            val selected = mode.orNull
            require(selected == null || selected == requested) {
                "tapik generation mode is already $selected and cannot be changed to $requested"
            }
            mode.set(requested)
        }

        private fun <Execution : TapikExecution> register(
            name: String,
            execution: Execution,
            action: Action<in Execution>
        ) {
            require(name.isNotBlank()) { "tapik execution names must not be blank" }
            require(executions.findByName(name) == null) { "tapik execution name '$name' is duplicated" }
            action.execute(execution)
            executions.add(execution)
            orderedExecutions.add(execution)
        }
    }
