import dev.akif.tapik.plugin.gradle.Mode
import dev.akif.tapik.plugin.gradle.OpenApiComponentNaming
import dev.akif.tapik.plugin.gradle.OpenApiFormat

// tag::plugin-application[]
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("dev.akif.tapik.plugin.gradle")
}
// end::plugin-application[]

// tag::dependency-configurations[]
dependencies {
    tapikApiDependency("com.example:library-api:1.0.0")
    tapikTarget("com.example:company-tapik-target:1.2.0")
}
// end::dependency-configurations[]

// tag::kotlin-configuration[]
tapik {
    mode(Mode.COMPILED_API_DEPENDENCY)
    outputRoot(layout.buildDirectory.dir("generated/custom"))

    openApi("public") {
        includeApis("Catalog")
        version("1.0.0")
        format(OpenApiFormat.JSON)
        componentNaming(OpenApiComponentNaming.QUALIFIED)
    }

    springRestClient("catalogClient") {
        packageName("com.example.generated")
        clientSuffix("Client")
    }

    springWebClient("catalogReactiveClient") {
        packageName("com.example.generated.reactive")
        clientSuffix("Client")
        coroutines(true)
    }

    springWebFlux("catalogReactiveServer") {
        packageName("com.example.generated.webflux")
        serverSuffix("Server")
        controllerSuffix("GeneratedController")
        coroutines(false)
    }

    ktorServer("catalogKtorServer") {
        includeApis("Catalog")
        packageName("com.example.generated")
        serverSuffix("Server")
        routesSuffix("Routes")
    }

    ktorClient("catalogKtorClient") {
        includeApis("Catalog")
        packageName("com.example.generated.ktor")
        clientSuffix("Client")
    }

    javaHttpClient("catalogJdkClient") {
        includeApis("Catalog")
        packageName("com.example.generated.jdk")
        clientSuffix("Client")
    }

    typescriptFetch("catalogTypeScript") {
        includeApis("Catalog")
        outputDirectory(file("../frontend/src/api/generated"))
    }

    target("companyDocs", "company-docs") {
        value("audience", "public")
        list("formats", "html", "markdown")
        objectValue("branding") {
            value("compact", true)
            list("audiences") {
                value("public")
                objectValue {
                    value("name", "partners")
                }
            }
        }
    }
}
// end::kotlin-configuration[]
