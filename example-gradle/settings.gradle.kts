import org.gradle.api.initialization.resolve.RepositoriesMode

pluginManagement {
    val localTapikRepository = providers.gradleProperty("tapikRepository").orNull
    repositories {
        if (localTapikRepository != null) {
            maven {
                name = "localTapik"
                url = uri(localTapikRepository)
                content { includeGroupByRegex("dev[.]akif([.].*)?") }
            }
        }
        gradlePluginPortal {
            content { excludeGroupByRegex("dev[.]akif([.].*)?") }
        }
        mavenCentral {
            content { excludeGroupByRegex("dev[.]akif([.].*)?") }
        }
    }
    // tag::plugin-versions[]
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.5.0"
        id("dev.akif.tapik.plugin.gradle") version
            providers.gradleProperty("tapikVersion").orElse(providers.provider {
                val rootPom = settingsDir.parentFile.resolve("pom.xml").readText()
                Regex("<artifactId>tapik-parent</artifactId>\\s*<version>([^<]+)</version>")
                    .find(rootPom)?.groupValues?.get(1)
                    ?: error("Could not read the tapik version from the root POM.")
            }).get()
    }
    // end::plugin-versions[]
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val localTapikRepository = providers.gradleProperty("tapikRepository").orNull
    repositories {
        if (localTapikRepository != null) {
            maven {
                name = "localTapik"
                url = uri(localTapikRepository)
                content { includeGroupByRegex("dev[.]akif([.].*)?") }
            }
        }
        mavenCentral {
            content { excludeGroup("dev.akif") }
        }
    }
}

rootProject.name = "tapik-example-gradle"
include("contract", "application", "ktor")
project(":contract").projectDir = file("../example-contract")
project(":application").projectDir = file("../example-application")
project(":ktor").projectDir = file("../example-ktor")
