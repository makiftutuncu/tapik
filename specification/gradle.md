# Gradle adapter specification

## Scope and identity

The Gradle adapter is a host for the same compiler-generated API registries, host-neutral generation targets,
selection rules, configuration tree, and generated artifacts used by other tapik hosts. It is published as
`dev.akif:tapik-plugin-gradle` and preserves the public Gradle plugin ID `dev.akif.tapik.plugin.gradle`.

The initial supported project type is Kotlin/JVM. Its supported toolchain intersection is Java 25, Kotlin 2.5.0, and
Gradle 9.1 through 9.9 inclusive. Compatibility coverage runs the complete Gradle functional suite against both Gradle
9.1 and 9.9 with that Java and Kotlin version; every version in that range is supported.
The tapik plugin does not turn a Java-only, Android, or Kotlin Multiplatform project into a Kotlin/JVM project. Android
and Kotlin Multiplatform integration are explicitly deferred; their compilations, variants, source sets, and packaging
rules are outside the initial adapter scope.

## Compiler-plugin attachment

Applying the tapik Gradle plugin also attaches `dev.akif:tapik-plugin-compiler` through Kotlin's
`KotlinCompilerPluginSupportPlugin` API. Its artifact version is exactly the applied tapik Gradle plugin version and its
compiler plugin ID is `dev.akif.tapik`. This attachment is automatic and has no user-facing compiler options: endpoint
definitions remain ordinary Kotlin values and API discovery remains the compiler-generated `ApiRegistry` service
provider rather than a second Gradle-specific description of the endpoints.

The compiler plugin is applicable to every compilation whose Kotlin platform type is JVM. It is not attached to
common, JavaScript, Android JVM, Native, or Wasm compilations. Project-type diagnostics remain separate from compiler
attachment: the generation adapter initially supports only projects applying `org.jetbrains.kotlin.jvm`, even if
another project type exposes an individual JVM-like compilation.

Each applicable compilation owns registry output in its own Kotlin classes directory and incremental registry state in
a project-local Gradle state directory. The incremental state's identity is the ordered pair of the Kotlin target
identity and compilation identity exposed by the Kotlin Gradle plugin. Neither identity is optional or inferred from
task names. Two targets with compilations having the same name, and two compilations of one target, therefore never
share registry state.

The registry index path is
`.gradle/tapik/compiler/<target-identity>/<compilation-identity>/registry.index`. Each identity occupies one
filesystem-safe path segment. Its canonical encoding starts with `id-`, retains only lowercase ASCII letters, digits,
`-`, and `_`, and percent-encodes every other UTF-8 byte using two uppercase hexadecimal digits. This makes the mapping
stable and injective even on case-insensitive filesystems, prevents separators and special directory names from
escaping their segment, and keeps ordinary lowercase Gradle identities readable.

A compilation containing eligible APIs writes one compiler-owned registry class and its
`META-INF/services/dev.akif.tapik.ApiRegistry` provider; a compilation without eligible APIs leaves no compiler-owned
registry class or service entry. On non-clean compilation, adding or changing APIs replaces the generated registry and
removing the last API removes the generated class and its entry while preserving other providers. The adapter supplies
only that compilation's index and complete source roots to the compiler integration. The compiler reconciles and
updates them without reading, pruning, or rewriting any other target or compilation's state. Gradle never synthesizes
registries or makes its own copy of endpoint definitions.

## Configuration model

The plugin contributes one `tapik` extension. Its output root is backed by a Gradle directory property, shared by all
tapik generation in the project, and defaults below the project's build directory at `generated/tapik`. Calling
`outputRoot` replaces that convention with a directory or directory provider. Direct target methods register entries
lazily in one internal managed named container. Each entry describes one invocation of one generation target and has:

- a unique, nonblank Gradle name used for diagnostics and stable execution identity;
- one nonblank target ID;
- exact API-ID include and exclude sets; and
- a target-owned configuration tree containing scalar, list, and object values.

Execution names do not select targets. A project may declare several differently named executions for the same target
with different API selections or target configuration. Their declaration order is observable: the adapter records,
snapshots, invokes, and reports executions in that order rather than the named container's lookup order. `includeApis`
and `excludeApis` append exact IDs to their respective managed sets. API selection retains the host-neutral rules: an
empty include set selects every discovered API, and exclusions are applied afterward. An ID present in both sets is
valid and excluded. Blank or unknown IDs and an empty final selection fail, while selected APIs retain catalog order.

The Kotlin DSL keeps the direct, typed, block-oriented style of tapik's earlier Gradle integration. Built-in targets
have dedicated entry methods and managed execution types; their known options are properties, booleans, or enums rather
than string keys and stringly typed values:

```kotlin
tapik {
    outputRoot(layout.buildDirectory.dir("generated/custom"))
    mode(Mode.COMPILED_API_DEPENDENCY)

    openApi("public") {
        includeApis("Catalog")
        version("1.0.0")
        format(OpenApiFormat.YAML)
    }

    springRestClient("catalogClient") {
        packageName("com.example.generated")
        clientSuffix("Client")
    }

    springWebClient("catalogReactiveClient") {
        packageName("com.example.generated.reactive")
        clientSuffix("Client")
        coroutines(true)
    }

    javaHttpClient("catalogJdkClient") {
        packageName("com.example.generated.jdk")
        clientSuffix("Client")
    }

    springWebMvc("catalogServer") {
        packageName("com.example.generated")
        serverSuffix("Server")
        controllerSuffix("GeneratedController")
    }

    springWebFlux("catalogReactiveServer") {
        packageName("com.example.generated.webflux")
        serverSuffix("Server")
        controllerSuffix("GeneratedController")
        coroutines(true)
    }

    ktorServer("catalogKtorServer") {
        packageName("com.example.generated")
        serverSuffix("Server")
        routesSuffix("Routes")
    }

    typescriptFetch("catalogTypeScript") {
        outputDirectory(file("../frontend/src/api/generated"))
    }
}
```

`mode(Mode.COMPILED_API_DEPENDENCY)` and `mode(Mode.SAME_PROJECT)` select where tapik loads APIs. No mode is
selected by default: applying the plugin without invoking generation remains valid, while invoking `tapikGenerate`
without a mode fails. Repeating the same mode is harmless, but selecting a different mode after one has already been
selected fails during configuration.

`openApi`, `springRestClient`, `springWebClient`, `springWebMvc`, `springWebFlux`, `ktorServer`, `ktorClient`,
`javaHttpClient`, and `typescriptFetch` each enable and configure their target, retaining the earlier plugin's
useful generator-block behavior. The optional argument is the execution's stable Gradle name, not the target ID or an
output name. A target has no executions when its method is absent, and the same target may have several differently
configured executions. The overload without a name uses the target ID as its execution name; additional executions of
that target therefore require explicit unique names. OpenAPI format and component naming are enums.
Known Spring, Ktor, and Java HttpClient naming options are dedicated string properties and are validated as Kotlin
names by their targets. The WebClient and WebFlux `coroutines` options are boolean properties.

`typescriptFetch` executions require an `outputDirectory`, a `DirectoryProperty` declared as a task output, because
their artifacts have the `EXTERNAL` kind and belong to a frontend build. The directory must lie outside `outputRoot`
and outside every other execution's output directory, and must be dedicated to generated code: Gradle restores it from
the build cache as a whole. Each such execution writes its directory with its own `ArtifactWriter` owner,
`gradle:tapikGenerate:<executionName>`. An external artifact from an execution type without its own output directory,
including a custom target, fails the task before output changes.

Custom service-loaded targets use `target(executionName, targetId) { ... }`. Only that escape hatch accepts target-owned
configuration names. Its overloaded scalar, list, and object builders construct the complete host-neutral
configuration value tree while retaining list and map declaration order; callers do not manipulate raw maps or encode
booleans as strings themselves. Adding a custom target does not require changing the Gradle plugin API.

The DSL methods write only to Gradle `Property`, `SetProperty`, `MapProperty`, `DirectoryProperty`, and managed nested
values. They do not resolve providers during configuration. Equivalent Groovy DSL uses the same methods, types, and
behavior rather than a separate compatibility API.

Optional built-in target properties have no Gradle conventions. An unset optional property remains absent from the
task's translated target configuration, while an explicitly set value is serialized with its target-defined name and
type. Defaults for OpenAPI format, pretty-printing, component naming, output templates, and Spring package and suffix
names are owned and applied by the corresponding generation target. Required OpenAPI version remains a typed Gradle
property so the adapter can report the execution name before worker loading.

Blank or duplicate execution names and blank custom target IDs fail when declared. Entering a built-in target block
always supplies its target ID, so a missing target is not representable. Selecting both modes fails during
configuration. Before `tapikGenerate` performs work, it rejects executions without a mode and delegates blank or
unknown filter IDs, duplicate discovered API IDs, and empty-result validation to the host-neutral selection model.
Include/exclude overlap is not rejected because exclusion wins. An applied plugin with no configured executions
remains valid so it may be used only to attach the compiler plugin, but invoking `tapikGenerate` without executions
fails clearly.

The extension-level output root is the only user-configured filesystem root. A target still returns normalized relative
artifact paths and never writes files. The Gradle adapter owns the layout and materialization beneath that root; target
configuration cannot redirect an artifact outside it.

## Output ownership and layout

`tapikGenerate` is the only Gradle task that produces the configured output root. It is cacheable and declares that
root as one output directory. Executions do not receive separate generation tasks or overlapping Gradle output
declarations, and tasks that compile or package generated artifacts consume directories from this tree without claiming
ownership of them.

The task declares the resolved API and target artifacts as normalized classpath inputs. Its value inputs include
the explicit mode, plugin version, and complete declaration-ordered execution definitions: execution and target IDs,
API selection, and the recursively nested target configuration. Worker result files are temporary implementation
details rather than additional task outputs.

The adapter routes each target artifact by its host-neutral kind before materialization:

| Artifact kind | Directory beneath the output root |
| --- | --- |
| `SOURCE` | `sources/` |
| `RESOURCE` | `resources/` |
| `DOCUMENTATION` | `documentation/` |
| `EXTERNAL` | none: the execution's own `outputDirectory` |

The target's normalized relative path is appended unchanged beneath the corresponding directory. Thus two artifacts
with the same target-relative path but different kinds remain distinct, while two artifacts of the same kind and path
claim the same materialized path. Source-set, resource, documentation, and packaging wiring uses these exact stable
directories rather than inspecting media types or target IDs.

The task snapshots executions in declaration order and uses that order for actual target invocation, not only later
aggregation or logging. One execution's `GenerationTarget.generate` call completes before the next declared execution
starts; executions within one project never overlap or overtake one another. Each result retains its target's artifact
order. The task generates all execution results before changing the output tree. Materialized paths are accumulated in
first-claim order and reported in that order; a compatible shared path appears once at the position of its first claim.

An artifact path is exclusive unless every claim for that materialized path has the same nonblank sharing key and
byte-identical UTF-8 content. A compatible set of claims is merged into one artifact. A missing or different sharing
key, or different content under the same key, fails the complete task with the path and conflicting execution names
before output is changed. This makes independently generated Spring client and server endpoint types shareable without
allowing a sharing key to hide divergent source.

After every target succeeds and the aggregate is conflict-free, the adapter passes one merged `GenerationResult` to
`ArtifactWriter` with the stable owner `gradle:tapikGenerate`. One write owns all routed paths regardless of which
execution produced them. On a later run, output absent from the complete aggregate is stale and is released, including
output from a removed or renamed execution. Compatible duplicate claims do not need separate persistent owners because
the aggregate retains the path while any current execution still claims it. The writer's ownership manifest remains
internal task output; exact-path collisions with files not owned by tapik fail without modifying the previous successful
tree.

After the single write succeeds, the task logs each materialized path once, relative to the Gradle project directory,
in the same first-claim order. Failed generation, incompatible duplicate claims, and writer preflight failures log no
successful paths and preserve the last successful output tree.

## Explicit generation modes

Every project using generation declares exactly one of two modes:

- **Compiled API dependency** reads APIs from artifacts on the dedicated `tapikApiDependency` configuration. It is intended
  for consumers of a separately compiled API and can make generated declarations available to ordinary main
  source compilation.
- **Same project** reads APIs from the current project's compiled Kotlin/JVM main output. It is intended for targets
  that must interpret APIs declared by that project; generated declarations are necessarily later than ordinary main
  source compilation. Targets whose output main source never references, such as documentation and external
  `typescriptFetch` artifacts, lose nothing in this mode.

The adapter never infers mode from resolved files, populated dependency configurations, output directories, task
names, requested tasks, or whether a registry happens to be visible. Explicit mode is part of the generation task's
input and every execution's diagnostic context. All executions in one project use that mode. Mixing modes would require
the same aggregated task to run both before and after main compilation, so it is not a supported configuration.

## Lifecycle and source visibility

The plugin registers one `tapikGenerate` task for the configured executions. Mode determines its relationship with the
Kotlin/JVM main compilation; task names, requested command-line tasks, and previously compiled files do not alter that
relationship.

| Mode | Registry input | Task relationship | Main-source visibility |
| --- | --- | --- | --- |
| Compiled API dependency | `tapikApiDependency` configuration | `compileKotlin` and `processResources` consume `tapikGenerate` outputs | Main source can use generated Kotlin |
| Same project | Compiled main output plus compile and runtime classpaths | `tapikGenerate` consumes the ordinary main compile and resource outputs; final main output also carries late producers | Main source cannot use generated Kotlin |

### Compiled API dependency mode

The `tapikApiDependency` configuration resolves compiled API artifacts and their runtime dependencies. Project
dependencies on API modules retain Gradle's normal producing-task dependencies, so generation never scans or
executes uncompiled source. `tapikGenerate` loads compiler-produced registries only from that resolved API
classpath.

Generation runs through Gradle's Worker API with classloader isolation. The isolated worker classloader contains the
Gradle adapter implementation and target classpath, but not the API classpath. The worker discovers
`GenerationTargetRegistry` providers only from that target classloader. It then creates a closeable child classloader
for the API classpath, makes the child the thread context classloader while loading `ApiRegistry` providers and
invoking targets, and restores the previous context classloader before closing the child on success or failure.

Target results cross the worker boundary through a versioned internal result file containing complete ordered artifact
values; user classes and target instances never become Gradle task state. Gradle scalar, list, and object configuration
values are recursively converted to the corresponding host-neutral `ConfigurationValue` tree inside the worker while
preserving map and list declaration order. Generation reuses `ApiCatalog`, `GenerationTargetCatalog`, `ApiSelection`,
and `GenerationEngine` rather than implementing Gradle-specific discovery or dispatch.

The generated Kotlin directory is registered lazily as a main Kotlin source directory backed by `tapikGenerate`.
Consequently `compileKotlin` runs generation first and compiles generated declarations together with application main
source. Application source may implement or invoke those declarations. The generated resource directory is likewise a
lazy input to `processResources`, so resources are copied into the ordinary main resource output and included in the
normal runtime artifact. These relationships come from providers and task dependencies rather than eager task
realization or string task-name ordering.

This source-set wiring is installed only for explicit compiled API dependency mode after the project has applied
`org.jetbrains.kotlin.jvm`. The providers point directly to `sources/` and `resources/` beneath the configured output
root and carry their producing `tapikGenerate` task dependency; the adapter does not inspect generated files to decide
whether either lifecycle edge exists.

Generated documentation remains an output of `tapikGenerate` only. It is neither a Kotlin source directory nor an
input to `processResources`, the runtime classpath, or `jar` packaging unless the consuming build deliberately adds a
separate publication step.

### Same-project mode

`tapikGenerate` reads the Kotlin/JVM main compile and processed-resource outputs together with both the main compile
and runtime dependency configurations. Those producer-aware file collections schedule ordinary Kotlin and Java
compilation plus resource processing without depending on the final `classes` lifecycle task. This guarantees that
the compiler-generated `ApiRegistry` service provider, Kotlin API classes, Java main classes, and processed
application resources exist before API loading. Running `tapikGenerate` directly from a clean checkout therefore
builds those prerequisites through the ordinary Gradle task graph.

The same-project API classpath is assembled from the main compiled-class directories, the processed main-resource
directory, main compile classpath, and main runtime classpath, in that order. Duplicate files retain their first
position, while the original producer dependencies of every contributing file collection remain attached. The compile
classpath makes `compileOnly` types exposed by API signatures loadable; the runtime classpath supplies
`runtimeOnly` implementations needed while registries and targets run. The classpath is captured before tapik adds any
late generated output, so `tapikGenerate` never consumes its own resource or class output. The dedicated API dependency
configuration is absent from this mode's registry classpath.

Late generated-source compilation uses the same main compiled-class directories, processed resources, compile
classpath, and runtime classpath. It can therefore compile generated declarations that mention a main `compileOnly`
type while retaining every dependency needed by target-generated code. This visibility does not add those dependencies
to the packaged runtime artifact; Gradle's ordinary dependency scopes remain authoritative.

For each applicable target and compilation, the Gradle adapter passes the compiler-attachment section's private
registry index and complete declared Kotlin source roots. The compiler integration retains eligible APIs from unchanged
active sources when Kotlin performs an incremental compilation. The registry therefore always describes that
compilation's complete current source set rather than only the dirty files compiled in that invocation. It reconciles
its own index against its current active source files, so deleted sources and a later clean compilation cannot retain
stale APIs or affect another compilation.

The adapter does not add same-project generated Kotlin to the ordinary main Kotlin sources. Doing so would require
`compileKotlin` to depend on generation while generation already depends on main compilation. Main source that needs a
generated declaration must move its endpoint definitions to a separately compiled project and use compiled API
dependency mode.

When same-project targets emit Kotlin, the `tapikGenerated` Kotlin/JVM compilation consumes only the generated source
and compiles against the completed main output and its runtime dependencies. Its `compileTapikGeneratedKotlin` task
writes to `build/classes/kotlin/tapikGenerated` and uses the stable `<project-name>_tapik_generated` module name,
distinct from the main compilation's module name. The normal `jar` includes both class directories and therefore both
distinct Kotlin module metadata files. Runtime consumers of the project receive the late classes without making them
inputs to ordinary main compilation or recompiling application source.

The adapter reports the same-project visibility boundary before ordinary main compilation. If main source refers to a
late generated declaration, compilation fails with the ordinary Kotlin diagnostic and tapik guidance to move endpoint
definitions to a separately compiled project and use compiled API dependency mode.

Same-project generated resources are materialized in their own resource directory after `tapikGenerate`. The normal
`jar` includes that directory, and runtime-consuming tasks receive it alongside the late classes. The adapter does not
rerun or overwrite `processResources`. Documentation remains outside all runtime and packaging inputs in this mode as
well.

The late class and resource directories join the final main output as producer-aware file collections rather than
plain directories. The resource collection is built by `tapikGenerate`; the class collection is built by
`compileTapikGeneratedKotlin`, whose dependency on `tapikGenerate` supplies generation transitively. Any task that
consumes the main source-set output or main runtime classpath inherits those producer dependencies through Gradle's
file-collection metadata, regardless of the task's type or name. This applies equally to the standard `jar`, custom
runtime consumers, archive and distribution tasks, and plugin-provided packaging tasks; the adapter does not maintain
an allowlist of known consumers.

Producer metadata is attached only to the final consumer-facing output. The API classpath captured for generation
retains the pre-generation main compile and resource outputs, which exclude both late directories. Consequently the
final `classes` lifecycle may inherit `tapikGenerate` and `compileTapikGeneratedKotlin` as output producers, while
`tapikGenerate` depends only on the ordinary pre-generation producers and never on `classes`. This preserves the
required ordering for final-output consumers without creating a `classes -> tapikGenerate -> classes` cycle.

The late Kotlin compilation and packaging tasks depend on `tapikGenerate`; `tapikGenerate` does not finalize or invoke
them when requested alone. A direct `tapikGenerate` command means exactly generation plus its declared prerequisites.
The dedicated late class directory is synchronized with the current generated sources, including nested classes and
its module metadata, without deleting any main-compilation output. There is no Gradle equivalent of Maven's special
direct mode, no reuse of unchecked stale main output, and no behavior branch based on how the task entered the graph.

## Dependencies and compatibility

The adapter keeps dependency declaration and resolution in separate Gradle configuration roles. `tapikApiDependency` and
`tapikTarget` are declarable, non-resolvable, non-consumable dependency scopes. Their respective internal
`tapikApiDependencyClasspath` and `tapikTargetClasspath` configurations are resolvable, non-consumable runtime classpaths.
They are absent from published project variants, and none extends or is extended by the project's ordinary compile or
runtime configurations:

- `tapikApiDependency` contains compiled API artifacts and their runtime dependencies. It has no default dependency;
  `tapikApiDependencyClasspath` is the registry input only in compiled API dependency mode. A project dependency retains its
  producing task dependency.
- `tapikTarget` contains generation-target providers and their runtime dependencies. The plugin adds every built-in
  target artifact, `dev.akif:tapik-target-openapi`, `dev.akif:tapik-target-spring-restclient`,
  `dev.akif:tapik-target-spring-webclient`, `dev.akif:tapik-target-spring-webmvc`,
  `dev.akif:tapik-target-spring-webflux`, `dev.akif:tapik-target-ktor-server`,
  `dev.akif:tapik-target-ktor-client`, `dev.akif:tapik-target-java-httpclient`, and
  `dev.akif:tapik-target-typescript-fetch`, at the applied plugin version. User-declared custom target artifacts are
  additive. `tapikTargetClasspath` presents built-in and custom targets through the same service-provider boundary.

The public dependency syntax is ordinary Gradle dependency notation:

```kotlin
dependencies {
    tapikApiDependency(project(":contract"))
    tapikTarget("com.example:company-tapik-target:1.2.0")
}
```

The built-in target modules are not implementation dependencies of the Gradle plugin and are not visible to project
source. API artifacts do not become ordinary application dependencies merely by being added to `tapikApiDependency`; an
application that imports endpoint declarations adds the API to its normal dependencies too.
The worker receives the two classpaths separately so API registries cannot implicitly contribute executable targets
and target artifacts cannot become API inputs.

Before loading any registry or target provider, the adapter inspects resolved components on every classpath used for
generation. This includes `tapikApiDependencyClasspath` in compiled API dependency mode, the main compile and runtime
classpaths in same-project mode, and `tapikTargetClasspath` in both modes. Every resolved external or project component
whose group is `dev.akif` and whose module name starts with `tapik-` must have exactly the applied Gradle plugin version.
The compiler-plugin
artifact is requested at that same version by construction. A mismatch fails before worker loading or output mutation
and reports the configuration, every conflicting coordinate and resolved version, the plugin version, and the
instruction to align the tapik platform and plugin declaration. Versions of third-party custom-target artifacts are
unrestricted, but any tapik modules in their transitive graphs remain subject to this rule.

Validation classifies selected components from Gradle's resolved component metadata rather than declared dependency
selectors, artifact filenames, or only `ModuleComponentIdentifier`. An external module retains its module component
identity. A same-build project dependency retains its project path, and a dependency substituted by an included build
retains that included-build and project identity. For either kind of project component, its advertised selected
group, module name, and version determine whether it is a `dev.akif:tapik-*` component and which version is validated.
Composite substitution therefore cannot hide an incompatible local tapik implementation behind the version requested
by the original external-module selector.

Each validation entry retains the classpath name, logical `group:module` coordinate, resolved version, and selected
component identity. A mismatch diagnostic identifies an external module, same-build project, or included-build project
as applicable, reports every conflict in stable order, and states the applied plugin version. Compatible project and
composite components proceed through the same classpath and service-loading boundaries as compatible external modules;
the component kind does not otherwise change generation behavior.

Applying the plugin before Kotlin/JVM is supported; compatibility validation waits until plugin application and lazy
configuration have had the opportunity to observe it. Running a tapik task without `org.jetbrains.kotlin.jvm`, or in
an Android or Kotlin Multiplatform project, fails with the detected project type and states that the initial adapter
supports Kotlin/JVM only. An unsupported Gradle, Java, or Kotlin version reports the detected and supported versions.
The compatibility suite treats Gradle 9.1 and 9.9 as separate required endpoints rather than testing only the build's
default wrapper version.

The detected project type and the Gradle, Java, and Kotlin versions that govern compatibility are stable task inputs,
not internal action-only state. Compatibility validation runs before worker loading or output mutation whenever those
inputs require task execution. A successful `UP-TO-DATE` or `FROM-CACHE` result is valid only for the same supported
environment identity that produced it; changing only a compatibility-affecting value cannot reuse task history or a
cache entry created under a different value. Unsupported environment identities cannot create successful cache
entries because their execution fails validation before generation.

## Incrementality and caching

Each Kotlin/JVM compilation keeps one tapik registry index beneath
`.gradle/tapik/compiler/<target>/<compilation>/registry.index`. The index is non-relocatable incremental analysis, not
an API artifact, compilation output, or semantic input. The adapter registers it as local state of the owning
Kotlin compile task, retains it across ordinary incremental executions, and removes it when `clean` removes that
compilation's outputs. Gradle also removes registered local state whenever compilation outputs are restored from the
build cache. Restored compiler output already contains the complete generated registry; before a later partial source
change, a cacheable compiler snapshot outside the published classes rebuilds a complete trustworthy index from
root-relative source identities rather than treating the changed source set as the entire API. The snapshot is an
implementation detail of compilation caching: it contains only source-to-API-type associations, is not packaged into
the API artifact, and never duplicates endpoint definitions.

Filesystem-valued compiler options are not ordinary scalar `SubpluginOption` inputs containing absolute paths. The
complete source-root set uses Kotlin Gradle's path-aware file option and remains associated with the compilation's
declared source inputs. The registry-index location uses an internal option because its absolute execution path has no
effect on compiler output and the file is declared separately as local state. Both values may be materialized as
absolute paths only when invoking the compiler; neither project location participates in the Kotlin compile cache key.
Equivalent API compilations in different project directories can therefore share cached class output, while
each workspace owns its own registry index.

`tapikGenerate` is cacheable and configuration-cache compatible. Its cache identity consists of the applied plugin
version, detected project type, supported-tool versions, ordered execution definitions including nested target
configuration, the normalized API classpath, and the normalized generation-target classpath. The project
directory and absolute locations of relocatable classpath entries are not inputs. The generated root is the task's
only output tree and is not itself part of the cache key.

An unchanged invocation is `UP-TO-DATE`. Deleting the generated root restores it from the local build cache, and moving
the same build and relative inputs to another project directory can reuse the same cached result. Changing API
bytecode, an API runtime dependency, a target artifact, API selection, nested target configuration, execution
order, or the applied plugin version invalidates generation. Changing the output root invalidates up-to-date state and
materializes the same result at the new location; the build cache may supply that content because destination paths do
not affect generated bytes.

All target executions in one project remain nested inputs of its single `tapikGenerate` task and share that task's one
output root. The adapter never creates one output-owning task per execution. Distinct projects retain distinct default
output roots and may run generation in parallel without overlapping output ownership. Every functional lifecycle is
exercised twice with the configuration cache, and the supported Gradle endpoints are exercised with Java 25 and Kotlin
2.5.0.

## Diagnostics

Target discovery uses only `tapikTargetClasspath`. Selecting an unknown ID reports the requested ID, execution name,
and sorted IDs available from that configuration, then explains how to add a custom artifact with
`tapikTarget(...)`. Before reporting an ordinary unknown target, the adapter checks the API classpath for that ID.
Finding it there produces a placement diagnostic explaining that target artifacts belong in `tapikTarget`, not
`tapikApiDependency` or application dependencies.

The API-side target lookup used for that placement check treats a classpath with no target-registry provider as
an empty catalog. Once a provider declaration is present, however, malformed service declarations, duplicate target
IDs, and provider linkage failures remain catalog-loading failures. They identify the execution, requested target,
and `tapikApiDependencyClasspath`, retain the original failure as their cause, and explain that target providers belong in
`tapikTarget`; they never degrade to the ordinary unknown-target diagnostic.

`ServiceConfigurationError` and `LinkageError` from target discovery identify `tapikTargetClasspath`, retain the
original cause, and point to provider declarations, runtime dependencies, and tapik version alignment. The
corresponding failures from API-registry discovery identify either `tapikApiDependencyClasspath` or the same project's main
compile and runtime classpaths according to mode, retain the cause, and point to compiler-generated registries,
API dependencies, and version alignment. Arbitrary target execution failures are not reclassified as loading
failures.
Every worker failure is additionally framed by the configured execution name and target ID.

An empty API catalog has a mode-specific diagnostic. Compiled API dependency mode tells the user to add an API compiled
with the tapik compiler plugin to `tapikApiDependency`; same-project mode states that main compilation produced no eligible
public concrete `Api` and points to compiler-plugin activation and the API eligibility rules. These failures, version
failures, unknown or misplaced targets, and unsupported project types all occur before the output tree is changed and
use lowercase `tapik` in their messages.

Duplicate API or target IDs identify the classpath side containing the invalid catalog. Selection and target
configuration failures retain the host-neutral cause while the worker frame identifies the execution and target.
Generation first completes every isolated execution and validates the merged result; therefore any discovery,
selection, configuration, target, or merge failure preserves the complete last successful output tree. Correcting the
inputs allows the same task to run normally, and a following unchanged invocation remains eligible for ordinary
`UP-TO-DATE` state.

## Host-neutral target boundary

Generation targets remain independent of Gradle. The adapter discovers `GenerationTargetRegistry` providers from its
generation-target dependency configuration and builds a `GenerationTargetCatalog`; it does not switch on known target
IDs or call built-in target implementations directly. Built-in and custom targets therefore cross the same service
provider, `GenerationRequest`, `ApiSelection`, `TargetConfiguration`, `GenerationEngine`, `GenerationResult`, and
`GeneratedArtifact` boundaries defined by the generation specification.

The execution's target ID selects exactly one discovered target. Target-specific configuration is translated into the
complete host-neutral configuration tree and validated by that target. Adding another target must not require a new
Gradle extension type, task implementation branch, or dependency from a target back to the Gradle API. The adapter
does not depend on or reuse Maven adapter types.

## Rewrite compatibility

Keeping the historical plugin ID is an application and discovery convenience, not DSL compatibility. The 0.6 Gradle
adapter is a new rewrite surface and is intentionally not source-compatible with the pre-rewrite scanning DSL.
The old generator container, package scanning, and options such as `basePackage`, `generatedPackageName`,
`endpointsSuffix`, or `markdownDocumentation` are not recognized or emulated. The new DSL happens to reuse the
`springRestClient` and `springWebMvc` names as direct execution-registration methods, but their blocks configure one
host-neutral target execution rather than the old scanning generators.

API discovery comes only from compiler-generated registries. Target selection comes only from named executions and
service-loaded target registries. Migration requires replacing old scanning configuration with ordinary tapik API
definitions, compiler-plugin activation, explicit generation mode, API or target dependencies, and named target
executions. From its 0.6 baseline, this public Gradle DSL follows tapik's documented pre-1.0 Semantic Versioning policy.

## Examples and documentation

The repository contains one runnable Gradle multi-project build with an API project named `contract` and an application
project. It reuses the same ordinary Kotlin API and application sources as the Maven example: it does not translate
endpoints into another model or maintain Gradle-specific endpoint definitions. The API project demonstrates same-project
OpenAPI generation; the application consumes that project through both its ordinary dependency and
`tapikApiDependency`, then generates OpenAPI, Spring RestClient, Spring WebClient, Java HttpClient, and Spring WebMVC
artifacts in compiled API dependency mode.

Public Gradle documentation takes Kotlin and Groovy DSL fragments from files exercised by the Gradle test suite or the
runnable example. It documents automatic compiler-plugin activation, explicit modes, dependency configurations,
declaration-ordered named executions, built-in and custom target configuration, generated layout, lifecycle task
relationships, diagnostics, and commands for both direct generation and ordinary compilation. Repository development
instructions keep the standalone Gradle build and example invocation separate from Maven's complete reactor command.
