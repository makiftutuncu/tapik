plugins {
    base
}

allprojects {
    group = "com.example.library"
    version = providers.gradleProperty("tapikVersion").orElse(providers.provider {
        val rootPom = rootProject.file("../pom.xml").readText()
        Regex("<artifactId>tapik-parent</artifactId>\\s*<version>([^<]+)</version>")
            .find(rootPom)?.groupValues?.get(1)
            ?: error("Could not read the tapik version from the root POM.")
    }).get()
}
