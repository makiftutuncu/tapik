# Generation specification

## Boundaries

Generation is independent of Maven, Gradle, command-line parsing, and a particular target. A target receives all APIs
selected for one execution, a host-neutral configuration tree, and returns generated artifacts without writing them.
Host adapters select lifecycle phases or tasks, translate their configuration syntax, declare inputs and outputs,
and materialize the returned artifacts.

A target also receives the generated packages already claimed by earlier executions writing to the same output, as a
map from generated package to the binary name of the API that owns it. Hosts derive the map from the endpoint-types
sharing keys of those executions; it is empty when no earlier execution exists. A target may return warnings with its
artifacts. Hosts log every warning through the build tool's warning log in the order returned; warnings never fail a
build. [Spring integrations](spring.md#stable-generated-identity) define how built-in targets use claimed packages.

Every target has a unique non-blank ID. Selecting an unknown target, registering duplicate target IDs, supplying no
APIs, or supplying APIs with duplicate IDs fails before target execution. Target-specific configuration is parsed and
validated by the target so every host observes the same behavior.

Optional built-in configuration defaults belong exclusively to generation targets. A host adapter translates only
values explicitly supplied by its user and omits every unset optional value from `TargetConfiguration`; it must not
copy a target's format, naming, formatting, package, suffix, or output defaults into build-tool conventions. The target
applies and validates the same defaults regardless of host. A host may still model a required option with a typed
property and an earlier, clearer diagnostic, but it passes the explicitly supplied value unchanged.

Each host-neutral generation execution may select APIs by exact ID with include and exclude sets. An empty include set
selects every discovered API; otherwise only included IDs are eligible. Exclusions are applied afterward and therefore
win when an ID is present in both sets. Selection preserves the catalog's canonical order. Blank filter values, unknown
IDs, and a selection that leaves no APIs fail before target execution so configuration mistakes cannot silently omit
artifacts.

Generation targets are contributed through host-neutral target registries discovered with Java's service-provider
mechanism. Build-tool adapters and future command-line applications load the same registries instead of hard-coding
known targets. Target IDs must be unique across all loaded registries and are ordered deterministically.

Service-provider visibility is directional and independent of ordinary class delegation. An API catalog reads
`ApiRegistry` service resources only from the API or application classpath it owns; providers inherited from a
build-tool, plugin, target, or other parent classloader are invisible to that catalog. A target catalog likewise reads
`GenerationTargetRegistry` service resources only from its configured target classpath; providers inherited from the
API/application side or another parent are invisible. The provider implementations still link against the shared
tapik interfaces supplied by the owning host. Hosts use child-only lookup for both service resource names, restore the
thread context classloader after every success or failure, and close disposable classloaders. A provider placed on the
opposite side can support a placement diagnostic, but it can never become part of the catalog being executed.

`common-plugin` provides target-neutral Kotlin source helpers for reading compiled type arguments and tapik tuples,
allocating and sanitizing Kotlin declaration names, escaping Kotlin string literals, deriving HTTP path templates and
status variant names, and rendering sealed data hierarchies with correct byte-array value semantics. Source-generating
targets use these shared rules rather than maintaining target-specific copies. Target compatibility, wire decoding and
encoding, and framework-specific decisions remain inside each target.

Server targets share one framework-free interpretation of compiled APIs from `tapik-common-server`, described in
[Server generation model](#server-generation-model). Client targets likewise share one interpretation from
`tapik-common-client`, described in [Client generation model](#client-generation-model). Documentation targets
interpret compiled APIs themselves.

## External artifacts

An artifact's host-neutral kind tells the host how the project build uses it: `SOURCE` artifacts are compiled,
`RESOURCE` artifacts are packaged, `DOCUMENTATION` artifacts are published or attached, and `EXTERNAL` artifacts belong
to a build outside the host project, such as TypeScript sources for a frontend. Hosts write external artifacts to the
execution's own output directory and never register them as sources, resources, or documentation. Maven writes them
to the execution's `outputDirectory`. Gradle writes them only for an execution that declares its own output directory,
as the `typescriptFetch` method does; an external artifact from any other execution fails generation before output
changes.

## Server generation model

`tapik-common-server` turns a compiled API into a server generation model: the generated API property, and for each
endpoint its handler name, documentation summary, method, path template, shared response type name, handler
parameters, wire inputs, request body, and outputs. Every server target builds its handler interface and adapters from
this model, so handler signatures are identical across server targets. A handler written for one server target
therefore has the same Kotlin shape as one written for another.

The model is derived from the endpoint values and their compiled types during generation and is never stored or used
as a source of endpoint definitions. Generated code still reads names, formats, defaults, media types, and matchers
through the endpoint values; the model holds only the Kotlin expressions that reach them and the names and types
needed to render source.

The model allocates handler names, handler parameter names, and the local names generated adapters use for raw wire
values, the request `Content-Type`, the request body bytes, and the `Accept` header. It exposes the raw names it has
reserved for each endpoint, so a target that needs additional local names allocates them without collisions. The API
property is the API type name in lower camel case followed by `Api`; a type whose lower-camel name is a Kotlin keyword,
such as `Class`, still yields the plain identifier `classApi`. Handler
parameter names never reuse the API property name.

When the API value is a Kotlin `object`, the model also exposes that object's reference as the property's default, and
every generated interface, client or server, declares the property with a getter returning the object. Implementations
then need not repeat it, and may still override it. An API created from a class has no single value to default to, so
its property stays abstract and implementations supply the instance. Raw local names are allocated after every handler parameter name
of the endpoint and avoid all of them and the API property, so a query named `accept` or `pageRaw` keeps its public
parameter name while the adapter's temporaries move aside. It
records whether a path variable is a remaining path, because frameworks spell remaining-path routes differently, and
the common path template uses tapik's `{*name}` spelling.

The model applies the checks every server target shares: compiled types must match runtime values, request body
alternatives must decode to one Kotlin type, each output's body alternatives must encode one Kotlin type, and
response headers must not declare `Content-Length`, nor `Content-Type` when the output can carry a body. Diagnostics
name the endpoint and the server target's display name. Targets add their own checks, such as methods a framework
cannot route, and their own names, such as framework mapping methods, on top of the model.

`tapik-common-server` also provides request value decoding for generated adapters. It decodes raw strings, repeated
strings, and body bytes through the endpoint's formats and reports a `DecodeResult.Failure` through a target-supplied
failure function, so every server target uses the same decoding messages while raising its framework's error.
Exceptions thrown directly by decoders propagate unchanged.

Model classes are public so targets in other modules can read them, but only `tapik-common-server` constructs them.
Their collections are unmodifiable snapshots in declaration order. `tapik-common-plugin` is an optional dependency of
`tapik-common-server`, so applications that use only the runtime negotiation functions do not receive the generation
SPI.

Generated Kotlin files shorten qualified declarations and add deterministic, lexicographically ordered imports.
The package directive is never treated as a type reference or shortened, including when namespace segments begin
with uppercase letters. It cannot compete with actual referenced declarations when import names are allocated.
Declarations from Kotlin/JVM default-import packages and the generated file's own package are shortened without an
explicit import. When a simple name conflicts with a generated declaration or another qualified declaration, the
conflicting reference remains qualified. Existing explicit imports, including imported top-level functions, are
retained and participate in collision detection. Import optimization only examines Kotlin code; string and character
literals and comments are preserved verbatim. The optimizer computes lexical code regions before locating or removing
package and import directives. Directive-looking lines and qualified references inside line comments, nested block
comments, KDoc, quoted strings, character literals, and triple-quoted strings are never interpreted or rewritten.

Generated artifact paths are relative and normalized. A generation result cannot contain the same path twice.
Configuration lists and maps and generation-result artifact lists are structural snapshots: later caller mutation and
mutation attempts through exposed collection values cannot change the validated configuration or result.

After successful materialization, host adapters log every written path in deterministic generation order. They display
a project-relative path when the project and output share a filesystem root and otherwise fall back to the normalized
absolute path. Path display and logging are post-commit reporting only: inability to relativize a path or any other
reporting failure cannot turn an already committed generation result into a failed build.

## Client generation model

`tapik-common-client` turns a compiled API into a client generation model: the generated API property, and for each
endpoint its method name, documentation summary, endpoint access expression, shared response type name, method
parameters, wire inputs, request body, and outputs. Every client target renders its methods from this model, so client
method signatures are identical across client targets. Code written against one generated client therefore has the
same Kotlin call shape when it switches to another.

The model follows the same boundary as the server model: it is derived from endpoint values and their compiled types
during generation, never stored or used as a source of endpoint definitions, and holds only the Kotlin expressions that
reach endpoint values and the names and types needed to render source.

Method parameters list required path variables, queries, headers, and request bodies before optional or defaulted
values, each group in declaration order. Optional values are nullable and default to `null`; defaulted values default to
the definition's value; fixed request headers are not parameters. A request body with several encoded representations
is exposed as the shared request-body choice type; with `noBody` also declared, the parameter is nullable and defaults
to `null`. Each path variable records whether it is a remaining path. Each output records its response variant, whether
it carries a `Status`, its encoded bodies, whether `noBody` is allowed, its response-field headers, its fixed headers, and
whether any of those headers is `Content-Type`.

The API property follows the server rule, so an API type named `Class` yields `classApi`, and method parameter names
never reuse it. Each endpoint also allocates the local names generated methods use for the endpoint value, the received
response, the decoded body, and a URI-builder lambda parameter, after every method parameter and response field name of
the endpoint, so an input named `response` keeps its public name while the local moves aside. Generated methods reach
the client's transport property through `this`, so a parameter with the same name cannot shadow it. A `clientSuffix`
that gives the client interface the source path or the declaration name of a shared endpoint type fails with a
diagnostic naming `clientSuffix`.

The model applies the checks every client target shares: compiled types must match runtime values, and request body
representations must encode one Kotlin type. Diagnostics name the API and endpoint ID, and the client target's display
name where the API itself is invalid. Targets add their own checks, such as headers a framework manages, on top of the
model.

Model classes are public so targets in other modules can read them, but only `tapik-common-client` constructs them.
Their collections are unmodifiable snapshots in declaration order. `tapik-common-plugin` is an optional dependency of
`tapik-common-client`.

## API registries

A compiled API artifact contributes an `ApiRegistry` containing all concrete Kotlin classes and objects extending `Api`.
Registration is automatic by default; generation-time include and exclude filters may narrow the resulting catalog
later. Registry-provider order and the order inside an individual registry are not ordering guarantees. A catalog
orders APIs canonically by ID across all artifacts and rejects duplicate API IDs. Endpoint order remains property
declaration order within each API.

Registry providers are generated during Kotlin compilation and exposed through a shared runtime discovery mechanism.
Maven and Gradle adapters consume these providers; a future command-line adapter can use the same providers.

For Kotlin/JVM, `plugin-compiler` inspects resolved compiler IR and selects every concrete public named class or object
whose type extends `Api`. Objects are referenced directly. API classes may be top-level or statically nested, must not
be `inner`, must not declare type parameters, and must expose a public constructor that lowers to JVM `()V`. A concrete
subclass may close type parameters inherited from an abstract API base class. Classes are instantiated once per
generated registry. The provider retains these instances and is exposed through the standard service-provider
mechanism; consumers do not rely on their internal order. Abstract API base classes are ignored. Unsupported API
visibility, generic shape, or construction fails compilation with a targeted diagnostic. The plugin does not execute
endpoint expressions, discover APIs reflectively, or create a second endpoint model. Compilations without a
concrete API type do not publish a compiler-generated registry provider.

Every delegated endpoint property reachable from a registered API, including properties declared by API base classes,
must be public. The same requirement applies to delegated API inclusion properties because generated targets follow
those properties to reach the original endpoint values. Private, protected, and internal properties fail API
compilation because generated targets access them from another package and potentially another module. Kotlin's
public-signature visibility rules likewise reject inaccessible model types exposed by a public endpoint or inclusion
property. Metadata inspection repeats these checks so APIs compiled without the current compiler plugin fail
before target source emission.

Each compiler output directory has one deterministic compiler-owned registry class and one corresponding entry in the
standard `ApiRegistry` service descriptor. Every compilation synchronizes those artifacts, including non-clean
recompilations: changed APIs replace the generated class, while a compilation with no valid concrete API removes the
generated class and its service entry. Other provider entries in the shared service descriptor are preserved, so a
manually supplied registry can coexist with the compiler-owned registry.

Incremental compilation maintains a compiler-owned per-source API index beside, rather than inside, the compiler output
directory. A partial IR compilation replaces the entries for compiled source files, retains entries for active but
unchanged source files, and removes entries whose source files no longer belong to the compilation. The complete index
is sorted deterministically before the single registry class is regenerated. A full compilation replaces the index,
and an empty index removes both its build state and generated registry artifacts. The index is build state and is never
packaged in the API artifact.

### Maven activation

`tapik-plugin-maven` is the single user-facing tapik build-plugin artifact. A Maven project adds that artifact as a
dependency of Kotlin's Maven plugin and enables the `tapik` compiler plugin, then uses the same artifact for one or
more `generate` executions. Its Maven-specific compiler adapter only activates the host-neutral compiler plugin; it
does not own discovery or generation behavior and does not introduce compiler options.

The Maven adapter loads API registries from the project's compile/runtime classpath and generation-target registries
from the Maven plugin realm. A custom target artifact must therefore be declared in `tapik-plugin-maven`'s
`<plugin><dependencies>`; adding it as an ordinary project dependency does not make it executable. An unknown-target
diagnostic lists targets visible in the plugin realm, and a target found only on the project classpath is diagnosed as
a misplaced plugin dependency. Generation-target service-provider or linkage failures identify the classpath side that
failed and point to target placement and tapik version alignment.

API-registry service-provider and linkage failures during project catalog loading are translated into exceptions with
project-classpath context. The diagnostic directs users to compiled API artifacts, missing runtime dependencies,
and compatible tapik versions; the original error remains the cause. Maven reports these failures through its normal
`MojoExecutionException` chain. Translation catches only `ServiceConfigurationError` and `LinkageError` from catalog
loading, not arbitrary errors or failures from subsequent target execution. Target-loading diagnostics are unchanged,
and the thread context class loader is restored even when registry loading fails.

Before generation, the Maven adapter compares the Maven plugin version with every resolved `dev.akif:tapik-*` project
dependency. An empty project-side set is tolerated; every discovered project tapik version must equal the plugin
version. Version skew fails before registry or target loading.

Generated registries travel with compiled API artifacts. A consuming Maven project discovers registries from
its own output and its compile classpath, combines every API deterministically, and applies the configured target to
all of them by default. Consuming an API dependency therefore behaves like compiling its endpoint definitions in the
current project.

## Compiled API types

Targets that generate typed source use a compiled view pairing each runtime `Api` and endpoint value with the
endpoint property's actual Kotlin return type and its property path from the selected root API. The type is read from
Kotlin class metadata, including classifiers, generic projections, nullability, type-alias abbreviations, outer types,
flexible upper bounds, and definitely non-null types. tapik does not infer model types from schemas, execute reflective
endpoint discovery, or create a second copy of endpoint definitions.

Runtime endpoint order remains authoritative. Declared properties from the concrete API and its API base classes are
matched to those endpoint values by their delegated property names. A composed API is traversed only through its
explicit inclusion values; the compiled property path for `Library.authors.list` is `authors`, `list`, while the
endpoint remains the original `Authors.list` value and its exact type is read from `Authors`. Missing, inaccessible,
widened, incompatible, or unreadable Kotlin metadata fails generation with the API and endpoint location in the
diagnostic.

Including an API does not remove that concrete API from generated registries or implicitly change generation
selection. The standalone and composed APIs are both ordinary selectable values; include/exclude filters determine
which artifacts an execution produces.

Typed source targets derive a neutral source type that keeps emitted spelling separate from the expanded classifier
identity. Type aliases are emitted by their source names while target semantics continue to use their expanded types;
containing types and generic projections are rendered without flattening their structure. Flexible platform types,
definitely-non-null types, and unresolved type parameters are rejected with their endpoint location until tapik can
reproduce them without losing information.

## OpenAPI target

The OpenAPI target accepts all APIs in one execution and generates one document artifact per API. Its host-neutral
configuration requires a document version and supports YAML or JSON format, pretty JSON, component naming, and a
relative output template. YAML is the default format and uses `{api}.openapi.yml`; JSON uses `{api}.openapi.json`.
The `{api}` placeholder expands to the API ID, and an explicit output template overrides either format-specific
default.

## Maven adapter

`dev.akif:tapik-plugin-maven` is a thin host adapter exposing one `generate` goal. Each Maven execution selects
one target and supplies its own target configuration. The goal runs in `process-classes` by default and resolves the
project compile and runtime classpath so same-module documentation targets can consume compiled API objects.
Compile-classpath entries retain Maven's order and precede runtime-only entries. Paths are normalized and duplicate
entries are passed to generation only once.

The adapter loads every compiler-generated API registry visible to the project classpath. Conflicting API IDs fail
generation. Each execution exposes `includeApis` and `excludeApis` collections outside `targetConfiguration`; these
are translated to the host-neutral API selection while target configuration remains target-owned. With neither
collection configured, every discovered API is generated.

Maven's `targetConfiguration` is a flat map of strings, and each entry becomes a scalar configuration value. The Gradle
adapter converts its typed scalar, ordered-list, and nested-object values to the same host-neutral configuration tree.

`outputDirectory` defaults to `${project.build.directory}/generated/tapik`. Target artifact paths are resolved below
that directory and written as UTF-8. Each Maven execution owns the paths it generated there. A later invocation of the
same execution removes its previously owned paths that are absent from the new result, while paths owned by other
executions and unowned files remain untouched. Artifacts are exclusively owned by default. Several executions may
co-own one path only when every claim declares the same nonblank sharing key; the key is the target's assertion that
the independently produced artifacts have one stable identity. A shared path remains until its final owner releases
it, including when another owner has already stopped producing it.

Before stale output is removed or new output is written, the host rejects an unowned destination path and every
cross-execution collision that does not carry a matching sharing key. An unowned collision reports its relative path
and requesting execution; a cross-execution collision reports the path and existing owner. Either leaves destination
bytes and the deterministic ownership manifest unchanged. Target generation and staging complete before destination
mutation, and ownership is updated only after artifact materialization succeeds, so generation, validation, and
collision failures preserve the last successful result.
The [Spring integration specification](spring.md#shared-generated-endpoint-types) applies these host-neutral sharing
rules to endpoint types emitted by independent client and server targets. Maven configuration is translated into
the host-neutral configuration model before target selection; Maven types do not cross into `common-plugin` or target
modules.

When an execution returns `SOURCE` artifacts, the adapter adds that execution's output directory as a project compile
source root. Source targets may therefore use either of two workflows:

- An execution in `generate-sources` consumes already compiled API dependencies. Generated source is available to
  the project's ordinary main compilation, preserving the existing workflow for client and handler implementations.
- An execution in `process-classes` consumes APIs declared by the current module after their endpoint values and
  compiler registry exist. The adapter compiles only those generated Kotlin files into the same main output without
  recompiling user sources or starting a nested Maven lifecycle.

The second workflow packages generated types alongside same-module APIs, but ordinary main sources compiled
earlier in the lifecycle cannot reference those newly generated types. Such implementations remain in a downstream
module or a later source set until compiler-integrated declaration generation exists. Each generated Kotlin compilation
uses the project's resolved classpath, Java 25 bytecode target, and a distinct module name so it does not replace the
main compilation's Kotlin module metadata.

Late generated Kotlin is compiled into a fresh per-execution staging directory. The Maven adapter then synchronizes
that execution's staged class files and runtime resources into the main output using build-state ownership outside the
packaged classes directory. Outputs absent from the latest successful execution are removed, including nested classes,
Kotlin module metadata, and registration descriptors after generated package or suffix changes. Outputs owned by other
executions and unowned application classes or resources are preserved. A new execution may join ownership of an
existing generated path only when its staged bytes are identical to the current output. Once an execution owns a
co-owned path, it may refresh that output while the other owner still has the preceding bytes; this permits staggered
regeneration, and the path remains until its final owner releases it.

Before stale deletion or copying begins, the adapter validates every staged path. An unowned exact-path collision or a
new owner's byte-incompatible collision fails. The former identifies the path and requesting execution; the latter
identifies the path and existing owner. Collision failure preserves application bytes, prior generated output, and the
deterministically written build-state ownership.

Lifecycle phase selection is part of the host configuration, not target behavior. Maven's default `process-classes`
phase applies when the `generate` goal is bound as an execution and the build reaches that phase. Invoking the goal
directly does not first execute the lifecycle phases needed to compile a same-module registry. A `compile` build reaches
compiled-API dependency executions explicitly bound to `generate-sources`, but intentionally does not reach a same-module
execution bound to `process-classes`.

The Maven adapter resolves an explicit mode before inspecting APIs or changing output. Lifecycle-bound executions
support exactly `generate-sources` (compiled API dependency mode, registration for ordinary compilation) and
`process-classes` (same-module mode, late compilation and synchronization). Other bindings, including
`process-sources`, `compile`, `test-compile`, and `package`, fail with a diagnostic naming the unsupported phase and
both supported alternatives. A missing phase on a lifecycle execution is invalid; it is not evidence of direct invocation.

Maven's CLI execution source identifies direct invocation, including `generate@executionId`, independently of a
configured phase. Direct mode performs the same late compilation and synchronization as `process-classes`, but does
not run user compilation or any preceding lifecycle phase. It requires an existing main output directory and at least
one API visible through compiled registries before selection; dependency registries are supported too. Missing
prerequisites fail before artifact writes and explain how to compile same-module APIs or use a compiled API dependency
with a `generate-sources` binding. Existing API selection validation remains unchanged in every mode.
Direct invocation logs that it reuses compiled output, which may be stale; users must compile changed endpoint definitions first.

When an execution returns `RESOURCE` artifacts, the Maven adapter adds exactly those relative paths beneath the
execution output directory as project resources. For a late `process-classes` execution or direct invocation it also materializes those
resources in the project's main output, keeping them packageable after Maven's normal resources phase has passed.
Source and documentation artifacts in the same directory are not copied into runtime classes.
