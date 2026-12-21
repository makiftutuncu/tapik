pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }

    val rootPom = file("../pom.xml").readText()
    fun versionOf(property: String): String =
        requireNotNull(Regex("<${Regex.escape(property)}>([^<]+)</${Regex.escape(property)}>").find(rootPom)).groupValues[1]

    plugins {
        id("org.jetbrains.kotlin.multiplatform") version versionOf("kotlin.version")
        id("org.jetbrains.dokka") version versionOf("dokka.version")
        id("com.vanniktech.maven.publish.base") version versionOf("maven.publish.version")
    }
}

rootProject.name = "tapik-value-types"
include("tapik-outcome")
project(":tapik-outcome").projectDir = file("../outcome")
