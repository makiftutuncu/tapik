// tag::imports[]
import dev.akif.tapik.plugin.gradle.Mode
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
    implementation(platform("io.ktor:ktor-bom:3.6.2"))
    // end::bom[]
    testImplementation(platform("io.kotest:kotest-bom:6.2.4"))

    // tag::compiled-api-dependencies[]
    implementation(project(":contract"))
    tapikApiDependency(project(":contract"))
    // end::compiled-api-dependencies[]

    // tag::ktor-dependencies[]
    implementation("dev.akif:tapik-target-ktor-server")
    implementation("io.ktor:ktor-server-netty-jvm")
    // end::ktor-dependencies[]

    // tag::ktor-client-dependencies[]
    implementation("dev.akif:tapik-target-ktor-client")
    implementation("io.ktor:ktor-client-cio-jvm")
    // end::ktor-client-dependencies[]

    testImplementation("io.ktor:ktor-server-test-host-jvm")
    testImplementation("io.ktor:ktor-client-mock-jvm")
    testImplementation("io.kotest:kotest-runner-junit5-jvm")
    testImplementation("io.kotest:kotest-assertions-core-jvm")
}

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

application {
    mainClass.set("com.example.library.ktor.LibraryKtorApplicationKt")
}

tasks.test {
    useJUnitPlatform()
}

tapik {
    // tag::mode[]
    mode(Mode.COMPILED_API_DEPENDENCY)

    // end::mode[]
    // tag::ktor-execution[]
    ktorServer {
        packageName("com.example.library.generated")
    }
    // end::ktor-execution[]

    // tag::ktor-client-execution[]
    ktorClient {
        packageName("com.example.library.generated")
    }
    // end::ktor-client-execution[]
}
