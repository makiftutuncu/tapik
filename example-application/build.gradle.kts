// tag::imports[]
import dev.akif.tapik.plugin.gradle.Mode
import dev.akif.tapik.plugin.gradle.OpenApiFormat
// end::imports[]
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    application
    id("dev.akif.tapik.plugin.gradle")
}

val tapikVersion = providers.gradleProperty("tapikVersion").get()

dependencies {
    // tag::bom[]
    implementation(platform("dev.akif:tapik-bom:$tapikVersion"))
    // end::bom[]
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.2.0"))
    testImplementation(platform("io.kotest:kotest-bom:6.2.4"))

    // tag::compiled-api-dependencies[]
    implementation(project(":contract"))
    tapikApiDependency(project(":contract"))
    // end::compiled-api-dependencies[]

    // tag::restclient-dependencies[]
    implementation("dev.akif:tapik-target-spring-restclient")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    // end::restclient-dependencies[]

    // tag::webclient-dependencies[]
    implementation("dev.akif:tapik-target-spring-webclient")
    implementation("org.springframework.boot:spring-boot-starter-webclient")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    // end::webclient-dependencies[]

    // tag::java-httpclient-dependencies[]
    implementation("dev.akif:tapik-target-java-httpclient")
    // end::java-httpclient-dependencies[]

    // tag::webmvc-dependencies[]
    implementation("dev.akif:tapik-target-spring-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    // end::webmvc-dependencies[]

    testImplementation("io.kotest:kotest-runner-junit5-jvm")
    testImplementation("io.kotest:kotest-assertions-core-jvm")
    testImplementation("org.springframework:spring-test")
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
        javaParameters.set(true)
    }
    sourceSets.test {
        kotlin.setSrcDirs(listOf(rootProject.file("application/src/test/kotlin")))
    }
}

application {
    mainClass.set("com.example.library.application.LibraryApplicationKt")
}

tasks.test {
    useJUnitPlatform()
}

// tag::compiled-api-dependency[]
tapik {
    // tag::mode[]
    mode(Mode.COMPILED_API_DEPENDENCY)

    // end::mode[]
    // tag::compiled-api-dependency-openapi[]
    openApi("public") {
        version(project.version.toString())
        format(OpenApiFormat.YAML)
    }
    // end::compiled-api-dependency-openapi[]

    // tag::api-selection[]
    openApi("filtered") {
        includeApis("Authors", "Catalog")
        excludeApis("Authors")
        version(project.version.toString())
        output("filtered/{api}.yml")
    }
    // end::api-selection[]

    // tag::restclient-execution[]
    springRestClient("client") {
        packageName("com.example.library.generated")
    }
    // end::restclient-execution[]

    // tag::webclient-execution[]
    springWebClient("reactive-client") {
        packageName("com.example.library.generated")
        clientSuffix("ReactiveClient")
    }
    // end::webclient-execution[]

    // tag::java-httpclient-execution[]
    javaHttpClient("jdk-client") {
        packageName("com.example.library.generated")
        clientSuffix("JdkClient")
    }
    // end::java-httpclient-execution[]

    // tag::typescript-fetch-execution[]
    typescriptFetch("frontend") {
        outputDirectory = layout.buildDirectory.dir("typescript/api")
    }
    // end::typescript-fetch-execution[]

    // tag::webmvc-execution[]
    springWebMvc("server") {
        packageName("com.example.library.generated")
    }
    // end::webmvc-execution[]
}
// end::compiled-api-dependency[]
