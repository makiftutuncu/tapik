import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinMultiplatform
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins {
    id("org.jetbrains.kotlin.multiplatform") apply false
    id("org.jetbrains.dokka") apply false
    id("com.vanniktech.maven.publish.base") apply false
}

val rootPom = file("../pom.xml").readText()
val jvmVersion = requireNotNull(Regex("""<jvm\.version>([^<]+)</jvm\.version>""").find(rootPom)).groupValues[1].toInt()
val tapikVersion = requireNotNull(
    Regex("""<artifactId>tapik-parent</artifactId>\s*<version>([^<]+)</version>""").find(rootPom)
).groupValues[1]
val buildRepository = layout.buildDirectory.dir("repository")

allprojects {
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    apply(plugin = "org.jetbrains.dokka")
    apply(plugin = "com.vanniktech.maven.publish.base")

    group = "dev.akif"
    version = tapikVersion
    description = when (name) {
        "tapik-outcome" -> "Platform-independent operation outcomes and errors"
        else -> "Platform-independent smart constructors and refined value types"
    }

    repositories {
        mavenCentral()
    }

    extensions.configure<KotlinMultiplatformExtension> {
        jvmToolchain(jvmVersion)
        jvm()
        js { nodejs() }
        iosArm64()
        iosSimulatorArm64()
        macosArm64()
    }

    extensions.configure<MavenPublishBaseExtension> {
        configure(KotlinMultiplatform(javadocJar = JavadocJar.Dokka(tasks.named("dokkaGeneratePublicationHtml"))))
        if (providers.gradleProperty("centralRelease").isPresent) {
            publishToMavenCentral()
            signAllPublications()
        }
    }

    extensions.configure<PublishingExtension> {
        repositories {
            maven {
                name = "build"
                url = uri(buildRepository)
            }
        }

        publications.withType<MavenPublication>().configureEach {
            pom {
                name.set(project.name.replace('-', ' '))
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
}

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.commonMain.dependencies {
        api(project(":tapik-outcome"))
    }
}
