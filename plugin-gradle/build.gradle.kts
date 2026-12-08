import com.vanniktech.maven.publish.GradlePlugin
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.SourcesJar
import java.net.URI
import org.gradle.api.tasks.WriteProperties
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.dokka")
    `java-gradle-plugin`
    `maven-publish`
    id("com.vanniktech.maven.publish")
}

val tapikVersion = extra["tapikVersion"] as String
val tapikRepository = extra["tapikRepository"] as File
val rootPom = rootProject.file("../pom.xml").readText()
val kotlinVersion =
    requireNotNull(Regex("""<kotlin\.version>([^<]+)</kotlin\.version>""").find(rootPom)?.groupValues?.get(1)) {
        "Cannot read kotlin.version from the root Maven POM"
    }
val testKitPlugins =
    configurations.create("testKitPlugins") {
        isCanBeConsumed = false
        isCanBeResolved = true
    }
val generationWorkerApi =
    configurations.create("generationWorkerApi") {
        isCanBeConsumed = false
        isCanBeResolved = true
    }
val generationWorkerTargets =
    configurations.create("generationWorkerTargets") {
        isCanBeConsumed = false
        isCanBeResolved = true
    }

dependencies {
    implementation("dev.akif:tapik-common-plugin:$tapikVersion")
    implementation("org.jetbrains.kotlin:kotlin-gradle-plugin-api:$kotlinVersion")
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")

    testImplementation(platform("io.kotest:kotest-bom:6.2.4"))
    testImplementation("io.kotest:kotest-runner-junit5-jvm")
    testImplementation("io.kotest:kotest-assertions-core-jvm")
    testImplementation(gradleTestKit())
    testKitPlugins("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
    generationWorkerApi("dev.akif:tapik-example-contract:$tapikVersion")
    generationWorkerTargets("dev.akif:tapik-target-openapi:$tapikVersion")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
    withSourcesJar()
    withJavadocJar()
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
        javaParameters.set(true)
    }
}

dokka {
    dokkaPublications.html {
        failOnWarning.set(true)
    }

    dokkaSourceSets.configureEach {
        reportUndocumented.set(true)
        sourceLink {
            localDirectory.set(projectDir.resolve("src/main/kotlin"))
            remoteUrl.set(
                URI("https://github.com/makiftutuncu/tapik/blob/v$tapikVersion/plugin-gradle/src/main/kotlin")
            )
            remoteLineSuffix.set("#L")
        }
    }
}

gradlePlugin {
    plugins {
        create("tapik") {
            id = "dev.akif.tapik.plugin.gradle"
            implementationClass = "dev.akif.tapik.plugin.gradle.TapikGradlePlugin"
            displayName = "tapik Gradle plugin"
            description = "Generates artifacts from type-safe tapik APIs"
        }
    }
}

extensions.configure<MavenPublishBaseExtension>("mavenPublishing") {
    configure(
        GradlePlugin(
            javadocJar = JavadocJar.Dokka(tasks.named("dokkaGeneratePublicationHtml")),
            sourcesJar = SourcesJar.Sources()
        )
    )
}

tasks.named<Jar>("javadocJar") {
    dependsOn(tasks.named("dokkaGeneratePublicationHtml"))
    from(layout.buildDirectory.dir("dokka/html"))
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set("tapik Gradle plugin")
            description.set("Generates artifacts from type-safe tapik APIs")
            url.set("https://tapik.akif.dev")
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/licenses/MIT")
                    distribution.set("repo")
                }
            }
            developers {
                developer {
                    id.set("makiftutuncu")
                    name.set("Mehmet Akif Tütüncü")
                    url.set("https://akif.dev")
                }
            }
            scm {
                connection.set("scm:git:https://github.com/makiftutuncu/tapik.git")
                developerConnection.set("scm:git:ssh://git@github.com/makiftutuncu/tapik.git")
                url.set("https://github.com/makiftutuncu/tapik")
                tag.set("HEAD")
            }
            issueManagement {
                system.set("GitHub")
                url.set("https://github.com/makiftutuncu/tapik/issues")
            }
        }
    }

    val verificationRepository = providers.gradleProperty("tapikPublishRepository")
    if (verificationRepository.isPresent) {
        repositories {
            maven {
                name = "tapikVerification"
                url = uri(verificationRepository.get())
            }
        }
    }
}

tasks.matching { it.name == "generateMetadataFileForPluginMavenPublication" }.configureEach {
    dependsOn("dokkaJavadocJar")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("tapik.repository", tapikRepository)
    systemProperty("tapik.version", tapikVersion)
    systemProperty("tapik.generation-worker.api-dependency-classpath", generationWorkerApi.asPath)
    systemProperty("tapik.generation-worker.target-classpath", generationWorkerTargets.asPath)
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(testKitPlugins)
}

val generatedPluginResources = layout.buildDirectory.dir("generated/plugin-resources")
val generatePluginProperties = tasks.register<WriteProperties>("generatePluginProperties") {
    destinationFile =
        generatedPluginResources
            .get()
            .file("dev/akif/tapik/plugin/gradle/plugin.properties")
            .asFile
    property("version", tapikVersion)
}

sourceSets.main {
    resources.srcDir(generatedPluginResources)
}

tasks.processResources {
    dependsOn(generatePluginProperties)
}

tasks.named("sourcesJar") {
    dependsOn(generatePluginProperties)
}
