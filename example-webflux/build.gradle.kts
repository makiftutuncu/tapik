import dev.akif.tapik.plugin.gradle.Mode
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    application
    id("dev.akif.tapik.plugin.gradle")
}

val tapikVersion = providers.gradleProperty("tapikVersion").get()

dependencies {
    implementation(platform("dev.akif:tapik-bom:$tapikVersion"))
    implementation(platform("org.springframework.boot:spring-boot-dependencies:4.2.0"))
    testImplementation(platform("io.kotest:kotest-bom:6.2.4"))

    implementation(project(":contract"))
    tapikApiDependency(project(":contract"))

    // tag::webflux-dependencies[]
    implementation("dev.akif:tapik-target-spring-webflux")
    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    // end::webflux-dependencies[]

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
}

application {
    mainClass.set("com.example.library.webflux.LibraryWebFluxApplicationKt")
}

tasks.test {
    useJUnitPlatform()
}

tapik {
    mode(Mode.COMPILED_API_DEPENDENCY)

    // tag::webflux-execution[]
    springWebFlux {
        packageName("com.example.library.generated")
    }
    // end::webflux-execution[]
}
