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
    val tapikVersion = providers.gradleProperty("tapikVersion").get()
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.5.0"
        id("dev.akif.tapik.plugin.gradle") version tapikVersion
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
include("contract", "application", "ktor", "webflux")
project(":contract").projectDir = file("../example-contract")
project(":application").projectDir = file("../example-application")
project(":ktor").projectDir = file("../example-ktor")
project(":webflux").projectDir = file("../example-webflux")
