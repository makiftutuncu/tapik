package dev.akif.tapik.plugin.gradle

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldContainExactly
import org.gradle.api.Action
import org.gradle.testfixtures.ProjectBuilder

class GradleExecutionConfigurationSpec :
    FunSpec({
        test("omit unset optional built-in target configuration") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
            extension.openApi("docs", Action { execution -> execution.version("1.0.0") })
            extension.springRestClient("client", Action {})
            extension.springWebMvc("server", Action {})

            extension.orderedExecutions.get()[0].generationConfiguration() shouldContainExactly
                linkedMapOf("version" to ScalarGradleConfigurationValue("1.0.0"))
            extension.orderedExecutions.get()[1].generationConfiguration() shouldContainExactly emptyMap()
            extension.orderedExecutions.get()[2].generationConfiguration() shouldContainExactly emptyMap()
        }

        test("translate explicitly configured built-in target values") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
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
            extension.springRestClient(
                "client",
                Action { execution ->
                    execution.packageName("com.example.client")
                    execution.clientSuffix("Remote")
                }
            )
            extension.springWebMvc(
                "server",
                Action { execution ->
                    execution.packageName("com.example.server")
                    execution.serverSuffix("Handler")
                    execution.controllerSuffix("Controller")
                }
            )

            extension.orderedExecutions.get()[0].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "version" to ScalarGradleConfigurationValue("2.0.0"),
                    "format" to ScalarGradleConfigurationValue("json"),
                    "pretty" to ScalarGradleConfigurationValue("false"),
                    "componentNaming" to ScalarGradleConfigurationValue("qualified"),
                    "output" to ScalarGradleConfigurationValue("api.json")
                )
            extension.orderedExecutions.get()[1].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "packageName" to ScalarGradleConfigurationValue("com.example.client"),
                    "clientSuffix" to ScalarGradleConfigurationValue("Remote")
                )
            extension.orderedExecutions.get()[2].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "packageName" to ScalarGradleConfigurationValue("com.example.server"),
                    "serverSuffix" to ScalarGradleConfigurationValue("Handler"),
                    "controllerSuffix" to ScalarGradleConfigurationValue("Controller")
                )
        }

        test("translate Ktor server values and omit unset ones") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
            extension.ktorServer("defaults", Action {})
            extension.ktorServer(
                "explicit",
                Action { execution ->
                    execution.packageName("com.example.ktor")
                    execution.serverSuffix("Handler")
                    execution.routesSuffix("Endpoints")
                }
            )

            extension.orderedExecutions.get()[0].generationConfiguration() shouldContainExactly emptyMap()
            extension.orderedExecutions.get()[1].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "packageName" to ScalarGradleConfigurationValue("com.example.ktor"),
                    "serverSuffix" to ScalarGradleConfigurationValue("Handler"),
                    "routesSuffix" to ScalarGradleConfigurationValue("Endpoints")
                )
        }

        test("translate Ktor client values and omit unset ones") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
            extension.ktorClient("defaults", Action {})
            extension.ktorClient(
                "explicit",
                Action { execution ->
                    execution.packageName("com.example.ktor")
                    execution.clientSuffix("KtorClient")
                }
            )

            extension.orderedExecutions.get()[0].generationConfiguration() shouldContainExactly emptyMap()
            extension.orderedExecutions.get()[1].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "packageName" to ScalarGradleConfigurationValue("com.example.ktor"),
                    "clientSuffix" to ScalarGradleConfigurationValue("KtorClient")
                )
        }

        test("translate Spring WebClient and Java HttpClient values and omit unset ones") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
            extension.springWebClient("webclient-defaults", Action {})
            extension.springWebClient(
                "webclient-explicit",
                Action { execution ->
                    execution.packageName("com.example.reactive")
                    execution.clientSuffix("ReactiveClient")
                    execution.coroutines(false)
                }
            )
            extension.javaHttpClient("java-defaults", Action {})
            extension.javaHttpClient(
                "java-explicit",
                Action { execution ->
                    execution.packageName("com.example.jdk")
                    execution.clientSuffix("JdkClient")
                }
            )

            val executions = extension.orderedExecutions.get()
            executions[0].generationConfiguration() shouldContainExactly emptyMap()
            executions[1].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "packageName" to ScalarGradleConfigurationValue("com.example.reactive"),
                    "clientSuffix" to ScalarGradleConfigurationValue("ReactiveClient"),
                    "coroutines" to ScalarGradleConfigurationValue("false")
                )
            executions[2].generationConfiguration() shouldContainExactly emptyMap()
            executions[3].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "packageName" to ScalarGradleConfigurationValue("com.example.jdk"),
                    "clientSuffix" to ScalarGradleConfigurationValue("JdkClient")
                )
        }

        test("translate Spring WebFlux values and omit unset ones") {
            val project = ProjectBuilder.builder().build()
            project.pluginManager.apply(TapikGradlePlugin::class.java)
            val extension = project.extensions.getByType(TapikExtension::class.java)
            extension.springWebFlux("defaults", Action {})
            extension.springWebFlux(
                "explicit",
                Action { execution ->
                    execution.packageName("com.example.reactive")
                    execution.serverSuffix("ReactiveServer")
                    execution.controllerSuffix("ReactiveController")
                    execution.coroutines(false)
                }
            )

            extension.orderedExecutions.get()[0].generationConfiguration() shouldContainExactly emptyMap()
            extension.orderedExecutions.get()[1].generationConfiguration() shouldContainExactly
                linkedMapOf(
                    "packageName" to ScalarGradleConfigurationValue("com.example.reactive"),
                    "serverSuffix" to ScalarGradleConfigurationValue("ReactiveServer"),
                    "controllerSuffix" to ScalarGradleConfigurationValue("ReactiveController"),
                    "coroutines" to ScalarGradleConfigurationValue("false")
                )
        }
    })
