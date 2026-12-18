plugins {
    base
}

allprojects {
    group = "com.example.library"
    version = providers.gradleProperty("tapikVersion").get()
}
