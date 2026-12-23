// tag::imports[]
import dev.akif.tapik.plugin.gradle.Mode
import dev.akif.tapik.plugin.gradle.OpenApiFormat
// end::imports[]
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("dev.akif.tapik.plugin.gradle")
}

// tag::api-dependencies[]
val tapikVersion = providers.gradleProperty("tapikVersion").get()

dependencies {
    implementation(platform("dev.akif:tapik-bom:$tapikVersion"))
    implementation("dev.akif:tapik-core-jvm")
    implementation("dev.akif:tapik-format-jackson")
}
// end::api-dependencies[]

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
        javaParameters.set(true)
    }
    sourceSets.test {
        kotlin.setSrcDirs(emptyList<String>())
    }
}

// tag::same-project[]
tapik {
    mode(Mode.SAME_PROJECT)

    openApi {
        version(project.version.toString())
        format(OpenApiFormat.YAML)
    }
}
// end::same-project[]
