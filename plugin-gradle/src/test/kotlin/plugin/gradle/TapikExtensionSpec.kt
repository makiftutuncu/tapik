package dev.akif.tapik.plugin.gradle

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder

class TapikExtensionSpec :
    FunSpec({
        test("provide typed targets without host-owned defaults") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.outputRoot.get().asFile shouldBe
                project.layout.buildDirectory
                    .dir("generated/tapik")
                    .get()
                    .asFile
            extension.mode.isPresent shouldBe false

            extension.openApi("docs", Action { execution -> execution.version("1.0.0") })
            extension.springRestClient("client", Action {})
            extension.springWebMvc("server", Action {})

            val executions = extension.orderedExecutions.get()
            executions.map { execution -> execution.name } shouldContainExactly listOf("docs", "client", "server")

            val openApi = executions[0] as OpenApiExecution
            openApi.targetId shouldBe "openapi"
            openApi.format.isPresent shouldBe false
            openApi.pretty.isPresent shouldBe false
            openApi.componentNaming.isPresent shouldBe false
            openApi.output.isPresent shouldBe false

            val restClient = executions[1] as SpringRestClientExecution
            restClient.packageName.isPresent shouldBe false
            restClient.clientSuffix.isPresent shouldBe false

            val webMvc = executions[2] as SpringWebMvcExecution
            webMvc.packageName.isPresent shouldBe false
            webMvc.serverSuffix.isPresent shouldBe false
            webMvc.controllerSuffix.isPresent shouldBe false
        }

        test("apply typed overrides and preserve execution declaration order") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.outputRoot(project.layout.projectDirectory.dir("generated-api"))
            extension.mode(Mode.COMPILED_API_DEPENDENCY)
            extension.springWebMvc(
                "server",
                Action { execution ->
                    execution.includeApis("Books", "Authors")
                    execution.excludeApis("Internal")
                    execution.packageName("com.example.generated")
                    execution.serverSuffix("Handler")
                    execution.controllerSuffix("GeneratedController")
                }
            )
            extension.openApi(
                "docs",
                Action { execution ->
                    execution.version("2.0.0")
                    execution.format(OpenApiFormat.JSON)
                    execution.pretty(false)
                    execution.componentNaming(OpenApiComponentNaming.QUALIFIED)
                    execution.output("api.json")
                }
            )
            extension.target(
                "company",
                "company-docs",
                Action { execution ->
                    execution.value("enabled", true)
                    execution.list("formats", "json", "yaml")
                    execution.objectValue(
                        "metadata",
                        Action { value ->
                            value.value("owner", "platform")
                            value.list(
                                "rules",
                                Action { rules ->
                                    rules.value(true)
                                    rules.objectValue(
                                        Action { rule -> rule.value("audience", "public") }
                                    )
                                }
                            )
                        }
                    )
                }
            )

            extension.outputRoot.get().asFile shouldBe
                project.layout.projectDirectory
                    .dir("generated-api")
                    .asFile
            extension.mode.get() shouldBe Mode.COMPILED_API_DEPENDENCY
            extension.orderedExecutions.get().map { execution -> execution.name } shouldContainExactly
                listOf("server", "docs", "company")

            val server = extension.orderedExecutions.get()[0] as SpringWebMvcExecution
            server.includeApis.get().toList() shouldContainExactly listOf("Books", "Authors")
            server.excludeApis.get().toList() shouldContainExactly listOf("Internal")
            server.packageName.get() shouldBe "com.example.generated"
            server.serverSuffix.get() shouldBe "Handler"

            val docs = extension.orderedExecutions.get()[1] as OpenApiExecution
            docs.version.get() shouldBe "2.0.0"
            docs.format.get() shouldBe OpenApiFormat.JSON
            docs.pretty.get() shouldBe false
            docs.componentNaming.get() shouldBe OpenApiComponentNaming.QUALIFIED
            docs.output.get() shouldBe "api.json"

            val company = extension.orderedExecutions.get()[2] as CustomTargetExecution
            company.targetId shouldBe "company-docs"
            company.configuration.get() shouldContainExactly
                linkedMapOf(
                    "enabled" to ScalarGradleConfigurationValue("true"),
                    "formats" to
                        ListGradleConfigurationValue(
                            listOf(
                                ScalarGradleConfigurationValue("json"),
                                ScalarGradleConfigurationValue("yaml")
                            )
                        ),
                    "metadata" to
                        ObjectGradleConfigurationValue(
                            linkedMapOf(
                                "owner" to ScalarGradleConfigurationValue("platform"),
                                "rules" to
                                    ListGradleConfigurationValue(
                                        listOf(
                                            ScalarGradleConfigurationValue("true"),
                                            ObjectGradleConfigurationValue(
                                                linkedMapOf("audience" to ScalarGradleConfigurationValue("public"))
                                            )
                                        )
                                    )
                            )
                        )
                )
        }

        test("create executions only for declared targets and allow repeated target types") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.orderedExecutions.get() shouldBe emptyList()

            extension.springRestClient(
                "internal",
                Action { execution -> execution.includeApis("Internal") }
            )
            extension.springRestClient(
                "public",
                Action { execution -> execution.includeApis("Public") }
            )

            val executions = extension.orderedExecutions.get()
            executions.map { execution -> execution.name } shouldContainExactly listOf("internal", "public")
            executions.map { execution -> execution.targetId } shouldContainExactly
                listOf("spring-restclient", "spring-restclient")
        }

        test("reject invalid configuration before generation") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            shouldThrow<IllegalArgumentException> { extension.openApi(" ", Action {}) }
            shouldThrow<IllegalArgumentException> { extension.target("custom", " ", Action {}) }

            extension.openApi("docs", Action { execution -> execution.version("1") })
            shouldThrow<IllegalArgumentException> { extension.springRestClient("docs", Action {}) }

            extension.mode(Mode.COMPILED_API_DEPENDENCY)
            extension.mode(Mode.COMPILED_API_DEPENDENCY)
            shouldThrow<IllegalArgumentException> { extension.mode(Mode.SAME_PROJECT) }
        }

        test("validate execution and mode requirements") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
            val task = project.tasks.named("tapikGenerate", TapikGenerateTask::class.java).get()

            shouldThrow<GradleException> { task.validateConfiguration() }

            extension.openApi(
                Action { execution ->
                    execution.includeApis("Books")
                    execution.excludeApis("Authors")
                    execution.version("1.0.0")
                }
            )
            shouldThrow<GradleException> { task.validateConfiguration() }

            extension.mode(Mode.SAME_PROJECT)
            task.validateConfiguration()
        }

        test("validate the supported Kotlin JVM toolchain before generation") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val task = project.tasks.named("tapikGenerate", TapikGenerateTask::class.java).get()

            shouldThrow<GradleException> { task.validateEnvironment() }.message shouldContain
                "supports Kotlin/JVM projects only"

            task.kotlinJvmProject.set(true)
            task.projectType.set("Kotlin/JVM")
            task.gradleVersion.set("9.0.0")
            shouldThrow<GradleException> { task.validateEnvironment() }.message shouldContain
                "supports Gradle 9.1 through 9.9"

            task.gradleVersion.set("9.10.0")
            shouldThrow<GradleException> { task.validateEnvironment() }.message shouldContain
                "supports Gradle 9.1 through 9.9"

            task.gradleVersion.set("9.9.4")
            task.javaVersion.set("24")
            shouldThrow<GradleException> { task.validateEnvironment() }.message shouldContain
                "supports Java 25"

            task.javaVersion.set("25")
            val previousKotlinVersion = "2.4.10"
            task.kotlinVersion.set(previousKotlinVersion)
            shouldThrow<GradleException> { task.validateEnvironment() }.message shouldContain
                "supports Kotlin $supportedKotlinVersion; detected Kotlin $previousKotlinVersion"

            task.kotlinVersion.set(supportedKotlinVersion)
            task.validateEnvironment()
        }

        test("register the generation task lazily") {
            val project = ProjectBuilder.builder().build()
            var realized = false
            project.tasks.withType(TapikGenerateTask::class.java).configureEach { realized = true }

            project.pluginManager.apply(TapikGradlePlugin::class.java)

            realized shouldBe false
            project.tasks.named("tapikGenerate", TapikGenerateTask::class.java).get()
            realized shouldBe true
        }

        test("give a single generation task sole ownership of the generated root") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
            extension.mode(Mode.COMPILED_API_DEPENDENCY)
            extension.openApi("docs", Action { execution -> execution.version("1.0.0") })
            extension.springRestClient("client", Action {})
            extension.springWebMvc("server", Action {})

            val generationTasks = project.tasks.withType(TapikGenerateTask::class.java).toList()

            generationTasks.map { task -> task.name } shouldContainExactly listOf("tapikGenerate")
            generationTasks
                .single()
                .outputs.files.singleFile shouldBe extension.outputRoot.get().asFile
        }

        test("register Ktor server executions with the target ID as the default name") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.ktorServer(Action {})
            extension.ktorServer("named", Action { execution -> execution.routesSuffix("Endpoints") })

            val executions = extension.orderedExecutions.get()
            executions.map { execution -> execution.name } shouldContainExactly listOf("ktor-server", "named")
            val defaults = executions[0] as KtorServerExecution
            defaults.targetId shouldBe "ktor-server"
            defaults.packageName.isPresent shouldBe false
            defaults.serverSuffix.isPresent shouldBe false
            defaults.routesSuffix.isPresent shouldBe false
            (executions[1] as KtorServerExecution).routesSuffix.get() shouldBe "Endpoints"
        }

        test("add the built-in Ktor server target to the target classpath") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)

            project.configurations
                .getByName("tapikTarget")
                .dependencies
                .map { dependency -> dependency.name } shouldContain "tapik-target-ktor-server"
        }

        test("register Ktor client executions with the target ID as the default name") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.ktorClient(Action {})
            extension.ktorClient("named", Action { execution -> execution.clientSuffix("KtorClient") })

            val executions = extension.orderedExecutions.get()
            executions.map { execution -> execution.name } shouldContainExactly listOf("ktor-client", "named")
            val defaults = executions[0] as KtorClientExecution
            defaults.targetId shouldBe "ktor-client"
            defaults.packageName.isPresent shouldBe false
            defaults.clientSuffix.isPresent shouldBe false
            (executions[1] as KtorClientExecution).clientSuffix.get() shouldBe "KtorClient"
        }

        test("add the built-in Ktor client target to the target classpath") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)

            project.configurations
                .getByName("tapikTarget")
                .dependencies
                .map { dependency -> dependency.name } shouldContain "tapik-target-ktor-client"
        }

        test("register Spring WebClient and Java HttpClient executions with their target IDs as default names") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.springWebClient(Action {})
            extension.springWebClient("reactive", Action { execution -> execution.coroutines(false) })
            extension.javaHttpClient(Action {})
            extension.javaHttpClient("named", Action { execution -> execution.clientSuffix("JdkClient") })

            val executions = extension.orderedExecutions.get()
            executions.map { execution -> execution.name } shouldContainExactly
                listOf("spring-webclient", "reactive", "java-httpclient", "named")
            val webClient = executions[0] as SpringWebClientExecution
            webClient.targetId shouldBe "spring-webclient"
            webClient.coroutines.isPresent shouldBe false
            (executions[1] as SpringWebClientExecution).coroutines.get() shouldBe false
            val javaClient = executions[2] as JavaHttpClientExecution
            javaClient.targetId shouldBe "java-httpclient"
            javaClient.clientSuffix.isPresent shouldBe false
            (executions[3] as JavaHttpClientExecution).clientSuffix.get() shouldBe "JdkClient"
        }

        test("add the built-in Spring WebClient and Java HttpClient targets to the target classpath") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)

            val targets =
                project.configurations
                    .getByName("tapikTarget")
                    .dependencies
                    .map { dependency -> dependency.name }
            targets shouldContain "tapik-target-spring-webclient"
            targets shouldContain "tapik-target-java-httpclient"
        }

        test("register TypeScript fetch executions that require an output directory") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.typescriptFetch(Action { execution -> execution.outputDirectory(project.file("frontend/api")) })
            extension.typescriptFetch("unset", Action {})

            val executions = extension.orderedExecutions.get()
            executions.map { execution -> execution.name } shouldContainExactly listOf("typescript-fetch", "unset")
            val configured = executions[0] as TypeScriptFetchExecution
            configured.targetId shouldBe "typescript-fetch"
            configured.externalOutputDirectory() shouldBe project.file("frontend/api")
            configured.generationConfiguration() shouldBe emptyMap()
            shouldThrow<IllegalArgumentException> { executions[1].validateConfiguration() }.message shouldBe
                "tapik execution 'unset' requires an outputDirectory"
            project.configurations
                .getByName("tapikTarget")
                .dependencies
                .map { dependency -> dependency.name } shouldContain "tapik-target-typescript-fetch"
        }

        test("register Spring WebFlux executions with the target ID as the default name") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)

            extension.springWebFlux(Action {})
            extension.springWebFlux("reactive", Action { execution -> execution.coroutines(false) })

            val executions = extension.orderedExecutions.get()
            executions.map { execution -> execution.name } shouldContainExactly listOf("spring-webflux", "reactive")
            val defaults = executions[0] as SpringWebFluxExecution
            defaults.targetId shouldBe "spring-webflux"
            defaults.coroutines.isPresent shouldBe false
            (executions[1] as SpringWebFluxExecution).coroutines.get() shouldBe false
            project.configurations
                .getByName("tapikTarget")
                .dependencies
                .map { dependency -> dependency.name } shouldContain "tapik-target-spring-webflux"
        }
    })
