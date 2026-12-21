pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }

    val rootPom = file("../pom.xml").readText()
    val kotlinVersion = requireNotNull(Regex("""<kotlin\.version>([^<]+)</kotlin\.version>""").find(rootPom)).groupValues[1]
    plugins {
        id("org.jetbrains.kotlin.multiplatform") version kotlinVersion
    }
}

rootProject.name = "tapik-value-types"
