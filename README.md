```
          Type-safe APIs in Kotlin

   /$$                         /$$ /$$
  | $$                        |__/| $$
 /$$$$$$    /$$$$$$   /$$$$$$  /$$| $$   /$$
|_  $$_/   |____  $$ /$$__  $$| $$| $$  /$$/
  | $$      /$$$$$$$| $$  \ $$| $$| $$$$$$/
  | $$ /$$ /$$__  $$| $$  | $$| $$| $$_  $$
  |  $$$$/|  $$$$$$$| $$$$$$$/| $$| $$ \  $$
   \___/   \_______/| $$____/ |__/|__/  \__/
                    | $$
                    | $$
                    |__/
```

tapik lets you define type-safe HTTP endpoints as Kotlin values and generate API documentation, clients, and server
interfaces from them.

## Start here

- [Read the documentation](https://tapik.akif.dev/docs/) for the quickstart, DSL guide, integrations, and build-tool
  references.
- [Open the Kotlin API reference](https://tapik.akif.dev/docs/api/).
- See an example project in [Maven](example-application/README.md) or [Gradle](example-gradle/README.md).

## An endpoint in Kotlin

```kotlin
import dev.akif.tapik.*
import dev.akif.tapik.format.jackson.jsonBody

data class Book(val isbn: String, val title: String)

object Books : Api() {
    val list by get(root / "books")
        .output(Status.Ok with jsonBody<List<Book>>())
}
```

This endpoint comes from the [runnable API source](example-contract/src/main/kotlin/com/example/library/contract/Books.kt).

Endpoints are ordinary values. Their inferred types retain paths, inputs, outputs, formats, presence, and declaration
order, so clients, servers, and documentation can use the same endpoints.

## Supported integrations

| Integration          | Artifact                                                                 |
|----------------------|--------------------------------------------------------------------------|
| Maven                | `dev.akif:tapik-plugin-maven`                                            |
| Gradle               | `dev.akif:tapik-plugin-gradle`, plugin ID `dev.akif.tapik.plugin.gradle` |
| OpenAPI 3.2.0        | `dev.akif:tapik-target-openapi`                                          |
| Spring RestClient    | `dev.akif:tapik-target-spring-restclient`                                |
| Spring WebClient     | `dev.akif:tapik-target-spring-webclient`                                 |
| Spring WebMVC        | `dev.akif:tapik-target-spring-webmvc`                                    |
| Spring WebFlux       | `dev.akif:tapik-target-spring-webflux`                                   |
| Ktor client          | `dev.akif:tapik-target-ktor-client`                                      |
| Ktor server          | `dev.akif:tapik-target-ktor-server`                                      |
| Java HttpClient      | `dev.akif:tapik-target-java-httpclient`                                  |
| TypeScript fetch     | `dev.akif:tapik-target-typescript-fetch`                                 |
| Kotlin serialization | `dev.akif:tapik-format-kotlinx`                                          |
| Jackson 3            | `dev.akif:tapik-format-jackson`                                          |
| Gson                 | `dev.akif:tapik-format-gson`                                             |

Use `dev.akif:tapik-core` from Kotlin Multiplatform and `dev.akif:tapik-core-jvm` from Maven JVM projects.
Import `dev.akif:tapik-bom` to keep all tapik artifacts on one version.
The [artifacts reference](https://tapik.akif.dev/docs/reference/artifacts.html) explains where each one belongs.

## Requirements

- Java 25
- Kotlin 2.5.0
- Maven 3.9+ or Gradle 9.1 through 9.9

The [quickstart](https://tapik.akif.dev/docs/getting-started.html) shows working paths for Maven and Gradle. See the
[Maven reference](https://tapik.akif.dev/docs/reference/maven.html) and
[Gradle reference](https://tapik.akif.dev/docs/reference/gradle.html) for complete configuration details.

## Build tapik for contributions

```shell
./mvnw verify
```

The standalone Gradle plugin has its own verification command:

```shell
./scripts/verify-gradle.sh
```

Build the core publications into `core/build/repository` for local consumption.
Use macOS to build all supported variants:

```shell
./plugin-gradle/gradlew -p core jvmTest jsNodeTest publishAllPublicationsToBuildRepository
```

The repository contains the [behavioral specifications](specification/README.md),
[source-backed documentation](docs/modules/ROOT/pages/index.adoc), and runnable examples. Start with the
[development guide](https://tapik.akif.dev/docs/development.html) before changing public behavior.

## AI use disclaimer

AI tools have assisted with tapik's development and documentation. The maintainers are responsible for the changes
they accept.

## License

tapik is available under the [MIT License](LICENSE).
