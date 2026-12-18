import dev.akif.tapik.plugin.gradle.Mode
import dev.akif.tapik.plugin.gradle.OpenApiComponentNaming
import dev.akif.tapik.plugin.gradle.OpenApiFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("dev.akif.tapik.plugin.gradle")
}

val tapikVersion = providers.gradleProperty("tapikVersion").get()

dependencies {
    tapikApiDependency("dev.akif:tapik-example-contract:$tapikVersion")
}

tapik {
    mode(Mode.COMPILED_API_DEPENDENCY)
    outputRoot(layout.buildDirectory.dir("gradle/raw"))

    openApi("openapi-default") {
        version(tapikVersion)
    }
    openApi("openapi-explicit") {
        version("$tapikVersion-explicit")
        format(OpenApiFormat.JSON)
        pretty(false)
        componentNaming(OpenApiComponentNaming.QUALIFIED)
        output("explicit/{api}.json")
    }
    springRestClient("restclient-default") {}
    springRestClient("restclient-explicit") {
        packageName("com.example.parity")
        clientSuffix("HttpClient")
    }
    springWebClient("webclient-default") {
        packageName("com.example.parity.webclient")
    }
    springWebClient("webclient-explicit") {
        packageName("com.example.parity")
        clientSuffix("ReactiveClient")
        coroutines(false)
    }
    javaHttpClient("java-httpclient-default") {
        packageName("com.example.parity.jdk")
    }
    javaHttpClient("java-httpclient-explicit") {
        packageName("com.example.parity")
        clientSuffix("JdkClient")
    }
    springWebMvc("webmvc-default") {}
    springWebMvc("webmvc-explicit") {
        packageName("com.example.parity")
        serverSuffix("HttpServer")
        controllerSuffix("Controller")
    }
    springWebFlux("webflux-default") {
        packageName("com.example.parity.webflux")
    }
    springWebFlux("webflux-explicit") {
        packageName("com.example.parity")
        serverSuffix("ReactiveServer")
        controllerSuffix("ReactiveController")
        coroutines(false)
    }
    ktorServer("ktor-default") {
        packageName("com.example.parity.ktor")
    }
    ktorServer("ktor-explicit") {
        packageName("com.example.parity")
        serverSuffix("KtorHandler")
        routesSuffix("Endpoints")
    }
    ktorClient("ktor-client-default") {
        packageName("com.example.parity.ktor")
    }
    ktorClient("ktor-client-explicit") {
        packageName("com.example.parity")
        clientSuffix("KtorClient")
    }
    typescriptFetch("typescript-fetch") {
        outputDirectory.set(layout.buildDirectory.dir("gradle/typescript"))
    }
}
