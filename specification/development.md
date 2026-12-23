# Development specification

## Toolchain

- Java 25
- Maven 3.9+ through the included wrapper
- Kotlin 2.5.0
- Kotest 6.2

The build fails outside the supported Java and Maven ranges.

## Workflow

Every observable behavior follows this sequence:

1. Amend the product or DSL specification.
2. Add the smallest Kotest spec that demonstrates the behavior and observe it fail.
3. Implement the smallest coherent production change that makes it pass.
4. Refactor while the complete reactor remains green.
5. Run `./mvnw verify` before handing off a change.

Compile-time behavior is covered by Kotest specifications that invoke Kotlin's K2 JVM compiler against isolated source
snippets using the module's test classpath. DSL compilation specifications also select the supported JVM target and run
without the tapik compiler plugin: valid type-level compositions must return `ExitCode.OK`, while operations
intentionally absent from the public type surface must return `ExitCode.COMPILATION_ERROR`. Positive neighboring cases
accompany failures where needed so a broad or accidental rejection cannot satisfy the specification.

Compiler-plugin specifications package the plugin classes produced by the current build, pass that artifact to the
same compiler through `-Xplugin`, and retain the exit code, diagnostics, and compiled output. They cover API and
property eligibility, stable tapik diagnostics, registry generation and loading, and clean or incremental registry
synchronization. Source-generating target specifications likewise compile emitted Kotlin when source validity is the
behavior under test.

Compilation specifications are required when code must or must not compile, when the compiler plugin must report a
particular tapik diagnostic, or when generated Kotlin must be accepted by the supported compiler.
Ordinary Kotest coverage remains responsible for runtime behavior such as value validation, ordering, snapshots,
codec round trips, target interpretation, rendering, and framework execution; compiling a snippet does not replace
those assertions.

## Continuous integration

Pull requests targeting `main` and pushes to `main` run a clean `./mvnw verify` on Linux with Temurin Java 25. CI uses
the Maven Wrapper and the Kotlin version declared by the parent build, so it verifies the minimum supported toolchain
without maintaining an independent version configuration. The workflow has read-only repository permissions, includes
every production, `test-`, and `example-` reactor module, and receives no publication credentials.

The standalone Gradle plugin is additionally verified with Java 25 on the minimum and maximum supported Gradle
versions, currently 9.1 and 9.9. Each matrix entry runs the complete plugin unit and TestKit suite, including the
configuration-cache, build-cache, non-clean, relocation, and parallel-execution fixtures, and builds the runnable
Gradle example. These jobs consume Maven-built tapik dependencies from a repository inside `target`; they do not read
the machine's ordinary Maven local repository or Gradle user home.

`./scripts/verify-gradle.sh` is the repeatable local equivalent of that CI matrix entry. It accepts the Gradle
executable through `GRADLE`, defaults to the standalone plugin wrapper, prepares fresh Maven and Gradle repositories
below `target`, installs the Maven-built artifacts there, and runs the complete Gradle verification. Deleting those
repositories cannot affect user-owned build-tool state.

The same verification runs the standalone fixture under `scripts/fixtures/host-parity` through both Maven and Gradle.
The fixture generates every built-in artifact kind once with target-owned defaults and once with explicit target
configuration. Verification removes only host layout and ownership files, then compares OpenAPI documents, generated
Kotlin sources, and Spring registration resources byte-for-byte. A host adapter therefore cannot silently redefine a
target default or translate an explicit value differently while both example builds still succeed independently.

## Publication

tapik releases are published to Maven Central under `dev.akif`. The parent and every production module inherit the
project name, description, URL, MIT license, developer, and source-control metadata required by Central. Production
JARs include their Kotlin sources and a per-module `javadoc`-classifier JAR containing Dokka's standard HTML output.
The classifier satisfies repository conventions without switching Dokka to its experimental Javadoc renderer. The
parent POM, the BOM POM, and every production artifact, including attached source and documentation artifacts, are
signed during a release build. POM-packaged artifacts do not attach empty source or documentation JARs.

Publication is opt-in through the Maven `release` profile. Ordinary builds, including CI's `./mvnw verify`, neither
load signing credentials nor contact Central. `./mvnw -Prelease -Dgpg.skip=true verify` is the credential-free local
check for release packaging; it must attach a `sources` JAR and a `javadoc` JAR to every production JAR module. An
authenticated `./mvnw -Prelease clean deploy` publishes the JVM-only reactor modules and waits for publication.

Core is the single Kotlin Multiplatform library. Its Gradle build publishes `tapik-core`, Gradle metadata, and
the JVM, JS, iOS ARM64, iOS simulator ARM64, and macOS ARM64 variants from a single macOS runner. Code in
`commonMain` depends only on the Kotlin standard library. Java scalar conveniences live in the JVM source set.

The Maven reactor builds the same common and JVM sources under `tapik-core-jvm` without invoking Gradle. JVM integration
modules use that coordinate. The Gradle build owns all Central publications for core, including its JVM variant.
The core root and every variant must be visible on Central before Maven publication. Release rehearsal checks the
packages and metadata without credentials.

Version preparation synchronizes the core npm lockfile's project and workspace versions with the Maven version.
The release candidate check rejects a stale lockfile before publishing. The lockfile keeps its dependency versions.

Modules whose folder begins with `test-` or `example-` remain installable for reactor and local integration builds, but
release packaging does not attach publication artifacts to them and Central deployment excludes them. The parent POM
remains publishable because published module POMs inherit their shared project metadata and build coordinates from it.

### Release rehearsal

`./mvnw -Prelease -Dgpg.skip=true -Dcentral.skipPublishing=true -Dtapik.release.rehearsal=true clean install` is the
credential-free packaging and external-consumption rehearsal. It never calls `deploy`. Normal `verify` builds do not
run the nested Maven build.

The opt-in Kotest rehearsal runs after production artifacts have been packaged. It stages the parent, BOM, production
POMs and JARs from this build into a fresh temporary Maven repository and checks each production sources and HTML
`javadoc` archive. No `test-` or `example-` artifacts enter this staged release. Third-party POM/JAR files may be copied
from the local Maven cache, but the entire `dev/akif` subtree is excluded before staging to prevent stale tapik artifacts
from hiding missing release files.

The consumer is a temporary copy of the runnable library API and application sources, with its own parent POM rather
than tapik's parent. It exercises compiler registries, same-module OpenAPI, compiled API dependency generation, generated
server/client compilation, and Spring behavior. Only source/example assets are copied, never generated `target` output.
The nested build uses the repository Maven Wrapper, an isolated local repository, and a bounded timeout. Its workspace,
staged artifacts, and build log remain available for inspection after success or failure.

Passing this unsigned local rehearsal does not validate GPG credentials, Central account permissions, or remote
publication. Those remain explicit release-operator checks; no release tag, GitHub release, push, or deployment is
performed by the rehearsal.

## Modules

tapik starts with one `dev.akif:tapik-core` artifact. Add another artifact only when a specification needs an
independently consumable boundary. Maven module folders are flat beneath the repository root and omit the
`tapik-` artifact prefix. Runtime and integration modules, except for `core`, begin with exactly one role prefix:
`common-`, `example-`, `format-`, `plugin-`, `target-`, or `test-`. The structural `bom` module has no role prefix.
Artifacts add `tapik-` before the complete module folder name. The Kotlin serialization
integration is therefore `dev.akif:tapik-format-kotlinx` with packages under `dev.akif.tapik.format.kotlinx`.

`plugin-` is reserved for integrations invoked by a compiler or build tool. Modules implementing the host-neutral
generation target SPI use `target-`, even when their generated artifacts integrate with a framework. Target IDs used
in generation configuration do not include this module-role prefix.

Kotlin source paths omit the common `dev/akif/tapik` package directories. A declaration in `dev.akif.tapik` lives
directly beneath `src/main/kotlin` or `src/test/kotlin`; subpackage paths begin after that common package.

| Module folder | Maven artifact |
| --- | --- |
| `bom` | `dev.akif:tapik-bom` |
| `core` | `dev.akif:tapik-core-jvm` |
| `common-format` | `dev.akif:tapik-common-format` |
| `common-plugin` | `dev.akif:tapik-common-plugin` |
| `common-server` | `dev.akif:tapik-common-server` |
| `common-spring` | `dev.akif:tapik-common-spring` |
| `format-gson` | `dev.akif:tapik-format-gson` |
| `format-jackson` | `dev.akif:tapik-format-jackson` |
| `format-kotlinx` | `dev.akif:tapik-format-kotlinx` |
| `plugin-compiler` | `dev.akif:tapik-plugin-compiler` |
| `plugin-gradle` | `dev.akif:tapik-plugin-gradle` |
| `plugin-maven` | `dev.akif:tapik-plugin-maven` |
| `target-openapi` | `dev.akif:tapik-target-openapi` |
| `target-spring-restclient` | `dev.akif:tapik-target-spring-restclient` |
| `target-spring-webclient` | `dev.akif:tapik-target-spring-webclient` |
| `target-spring-webmvc` | `dev.akif:tapik-target-spring-webmvc` |
| `target-spring-webflux` | `dev.akif:tapik-target-spring-webflux` |
| `target-ktor-server` | `dev.akif:tapik-target-ktor-server` |
| `target-ktor-client` | `dev.akif:tapik-target-ktor-client` |
| `target-java-httpclient` | `dev.akif:tapik-target-java-httpclient` |
| `target-typescript-fetch` | `dev.akif:tapik-target-typescript-fetch` |
| `test-fixtures` | `dev.akif:tapik-test-fixtures` |
| `example-contract` | `dev.akif:tapik-example-contract` |
| `example-application` | `dev.akif:tapik-example-application` |
| `example-ktor` | `dev.akif:tapik-example-ktor` |
| `example-webflux` | `dev.akif:tapik-example-webflux` |

`tapik-bom` is a published Maven BOM that manages one release version for every published tapik production artifact.
It excludes all non-production `test-` and `example-` artifacts. Users import the BOM in project
`dependencyManagement` and omit versions from their ordinary tapik dependencies. Maven build-plugin versions and
dependencies declared inside a build plugin remain explicitly versioned because project dependency management does
not govern those scopes.

`plugin-gradle` is a standalone Gradle build inside the Maven-primary repository rather than a Maven reactor module.
Its project version is read from the root POM, which remains the single release-version authority; an explicitly
supplied `tapikVersion` must match or configuration fails. The build resolves repository-produced tapik dependencies
only from an explicitly supplied isolated Maven repository and never calls `mavenLocal()`. Maven Central and the Gradle
Plugin Portal supply third-party build dependencies, but their repository filters cannot satisfy `dev.akif` artifacts.
The Gradle build publishes `dev.akif:tapik-plugin-gradle` and the marker for `dev.akif.tapik.plugin.gradle`; the BOM
manages the implementation artifact alongside Maven-built production artifacts.

The Gradle publication uses the same `dev.akif:tapik-plugin-gradle` coordinates, version, project URL, MIT license,
developer, source-control metadata, sources, and Dokka HTML `javadoc` archive as Maven publications. It also publishes
the `dev.akif.tapik.plugin.gradle` marker artifact required by the `plugins` block. A repository-local publication task
publishes both artifacts into an explicitly configured isolated repository for verification; ordinary checks never
contact a remote publication service. Portal metadata declares the configuration-cache compatibility exercised by the
functional suite.

Maven Central publication precedes Gradle Plugin Portal publication. The release operator first publishes and verifies
the parent, BOM, and every Maven-built production dependency, then validates the Gradle plugin publication, then
publishes the plugin marker and implementation to the Portal. A plugin version must not become observable through the
Portal while any tapik dependency with that version is unavailable from Maven Central.

The Gradle release rehearsal publishes the implementation, sources, Dokka HTML API documentation, and marker into a
fresh isolated Maven repository. It then copies only the Gradle consumer build files and ordinary example sources into
a temporary workspace outside the source checkout. The copied build resolves the plugin through its published marker
and resolves every `dev.akif` dependency exclusively from that staged repository. Its Gradle user home is isolated and
the build does not use `mavenLocal()`, an included plugin build, TestKit plugin-classpath injection, or paths back to the
checkout. The retained workspace and build log make a missing marker, publication artifact, dependency, or generated
output diagnosable.

`core` remains dependency-free. Format integrations are opt-in API dependencies: neither core nor generation targets
select a serialization library for the user. An API may use one integration, combine multiple integrations,
or construct core `Format` values directly; targets consume only the concrete formats already attached to the endpoint
values.

`common-format` provides the independently consumable provider-authoring boundary shared by format integrations. It
depends only on `core` and contains immutable schema-provider registries, the shared built-in scalar schema catalog,
registry-aware weak format caching, consistent decoding-failure conversion, and the common schema-derivation exception.
Serialization-library introspection, configuration, codecs, and user-facing registry wrappers and builders remain in
their respective `format-` modules.

`common-format` also attaches a test fixture containing provider-neutral byte-array codec and schema conformance
cases. Format integrations supply their own model, expected wire representation, and expected core schema to the same
cases. This keeps behavioral parity testable without introducing a production dependency between integrations.

`format-kotlinx` depends on `common-format` and Kotlin serialization, and converts its serializers into core codecs and
schemas without leaking Kotlin serialization types into endpoint definitions. Projects that choose another integration
do not depend on `format-kotlinx` or enable the Kotlin serialization compiler plugin. Dependencies used internally to
render a target's own artifact are separate from API format integrations and do not choose how endpoint values are
encoded.

`format-jackson` depends on `common-format`, Jackson 3 databind, and its Kotlin module. It converts configured
`ObjectMapper` behavior and Kotlin types into the same core codec and schema values without depending on
`format-kotlinx`.

`format-gson` depends on `common-format`, Gson, and Kotlin reflection, and uses `dev.akif.tapik.format.gson`. It
converts a configured `Gson` instance and Kotlin types into the same core codec and schema values without depending on
another format integration.

`core` exposes the API registry provider interface used by compiler-generated code. The `common-plugin` module defines
host-neutral registry loading, target configuration, target execution, and generated artifact types.
Target modules and Maven or Gradle adapters depend on `common-plugin`; a future command-line adapter would depend on it
as well. The module must not depend on any build-tool API.

Shared Spring integration code lives in `common-spring` under `dev.akif.tapik.common.spring`. The
`target-spring-restclient`, `target-spring-webclient`, `target-spring-webmvc`, and `target-spring-webflux` packages are
respectively `dev.akif.tapik.target.spring.restclient`, `dev.akif.tapik.target.spring.webclient`,
`dev.akif.tapik.target.spring.webmvc`, and `dev.akif.tapik.target.spring.webflux`. `target-java-httpclient` uses `dev.akif.tapik.target.java.httpclient`, and
`target-typescript-fetch` uses `dev.akif.tapik.target.typescript.fetch`.

Other module packages follow the same folder-name hierarchy: `common-format` uses `dev.akif.tapik.common.format`,
`common-plugin` uses `dev.akif.tapik.common.plugin`, `plugin-compiler` uses `dev.akif.tapik.plugin.compiler`,
`target-openapi` uses `dev.akif.tapik.target.openapi`, and `plugin-maven` uses `dev.akif.tapik.plugin.maven`. Example
packages describe their domain instead of the build mechanism. The library example uses
`com.example.library.contract` and `com.example.library.application` so its source can be copied into an ordinary
project without carrying tapik's internal test naming.

The non-production `test-fixtures` module contains ordinary tapik definitions grouped by domain package. Its initial
`dev.akif.tapik.test.fixtures.library` package covers books, authors, and rentals. Target modules consume this artifact
in their tests so every interpreter is verified against the same API definitions instead of maintaining target-specific
fixtures.

Non-production modules remain installable so reactor and local integration builds can resolve them, but they must be
excluded from deployment. This applies to every `test-` and `example-` module; release deployment publishes only
production modules.

The `example-contract` and `example-application` modules form the runnable Maven example and own the end-to-end Maven
coverage. The API module publishes ordinary endpoint values, Jackson-backed formats, and a compiler-generated registry; its
OpenAPI execution also verifies the same-module `process-classes` workflow. The application consumes that compiled
API artifact and runs OpenAPI, Spring RestClient, Spring WebClient, Java HttpClient, and Spring WebMVC generation
during `generate-sources`, allowing its main source to implement generated servers and construct generated clients
backed by Spring's `RestClient` and `WebClient` and by the JDK's `HttpClient`. API selection,
BOM coverage, generated-source compilation, Spring runtime behavior, and golden OpenAPI artifacts are verified here
rather than in parallel Maven-only fixture modules. The example is built and tested in the normal reactor so its
documented configuration cannot drift from supported behavior.

The `target-openapi` module interprets explicitly supplied `Api` values directly. It does not require a
compiler-generated registry, scan the classpath, or make a second copy of API definitions. Its public types describe
the OpenAPI output itself, and deterministic JSON and YAML renderers expose those same document values.
