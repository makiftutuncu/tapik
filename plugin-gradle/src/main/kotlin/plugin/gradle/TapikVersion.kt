package dev.akif.tapik.plugin.gradle

import java.util.Properties

private val pluginProperties: Properties by lazy {
    val resource = "dev/akif/tapik/plugin/gradle/plugin.properties"
    val stream =
        requireNotNull(TapikGradlePlugin::class.java.classLoader.getResourceAsStream(resource)) {
            "Missing tapik Gradle plugin version resource '$resource'"
        }
    Properties().apply { stream.use(::load) }
}

internal val tapikVersion: String by lazy {
    requireNotNull(pluginProperties.getProperty("version")) {
        "Missing tapik Gradle plugin version"
    }
}

internal val supportedKotlinVersion: String by lazy {
    requireNotNull(pluginProperties.getProperty("kotlinVersion")) {
        "Missing tapik Gradle plugin Kotlin version"
    }
}
