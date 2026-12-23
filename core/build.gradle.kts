import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinMultiplatform

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.dokka")
    id("com.vanniktech.maven.publish.base")
}

val rootPom = file("../pom.xml").readText()
val jvmVersion = requireNotNull(Regex("""<jvm\.version>([^<]+)</jvm\.version>""").find(rootPom)).groupValues[1].toInt()
val tapikVersion = requireNotNull(
    Regex("""<artifactId>tapik-parent</artifactId>\s*<version>([^<]+)</version>""").find(rootPom)
).groupValues[1]

group = "dev.akif"
version = tapikVersion
description = "Type-safe HTTP contracts for Kotlin Multiplatform"

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(jvmVersion)
    jvm {
        compilerOptions { javaParameters.set(true) }
    }
    js { nodejs() }
    iosArm64()
    iosSimulatorArm64()
    macosArm64()

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    applyDefaultHierarchyTemplate()
    sourceSets {
        val commonMain by getting
        val nonJvmMain by creating { dependsOn(commonMain) }
        val jsMain by getting { dependsOn(nonJvmMain) }
        val nativeMain by getting { dependsOn(nonJvmMain) }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

mavenPublishing {
    configure(KotlinMultiplatform(javadocJar = JavadocJar.Dokka(tasks.named("dokkaGeneratePublicationHtml"))))
    if (providers.gradleProperty("centralRelease").isPresent) {
        publishToMavenCentral()
        signAllPublications()
    }
}

publishing {
    repositories {
        maven {
            name = "build"
            url = uri(layout.buildDirectory.dir("repository"))
        }
    }

    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("tapik core")
            description.set(project.description)
            url.set("https://tapik.akif.dev")
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/licenses/MIT")
                }
            }
            developers {
                developer {
                    id.set("makiftutuncu")
                    name.set("Mehmet Akif Tütüncü")
                }
            }
            scm {
                connection.set("scm:git:https://github.com/makiftutuncu/tapik.git")
                url.set("https://github.com/makiftutuncu/tapik")
            }
        }
    }
}
