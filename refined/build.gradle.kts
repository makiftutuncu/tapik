import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    `maven-publish`
}

group = "dev.akif"
val rootPom = file("../pom.xml").readText()
version = requireNotNull(
    Regex("""<artifactId>tapik-parent</artifactId>\s*<version>([^<]+)</version>""").find(rootPom)
).groupValues[1]

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(25)
    jvm {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_1_8)
    }
    js {
        nodejs()
    }
    iosArm64()
    iosSimulatorArm64()
    macosArm64()
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(8)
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
            name.set("tapik refined value types")
            description.set("Platform-independent smart constructors and decoding results")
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
