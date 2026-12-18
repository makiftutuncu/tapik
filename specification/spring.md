# Spring integration specification

## Shared Spring boundary

`tapik-common-spring` contains only conversions needed by more than one Spring integration. It maps tapik methods,
statuses, media types, and headers to and from Spring's HTTP model without interpreting endpoints. All standard tapik
methods, including `CONNECT` and `QUERY`, remain representable even when Spring does not expose named constants for
them. Content negotiation is not Spring-specific and lives in `tapik-common-server`.

Request-URI assembly from a Spring `UriBuilder` and response body media-type selection behave identically for every
generated Spring client, so they also live once in `tapik-common-spring`. They operate on encoded URI values and on
received headers, media type, and body emptiness rather than on a client's response type. Each client target keeps its
own public runtime functions, named for that target, which delegate to these shared rules.

## RestClient transport

### Shared generated endpoint types

Every generated Spring API namespace contains one target-neutral endpoint-types source named from the API type with an
`Endpoints` suffix. For example, the namespace for `Books` contains `BooksEndpoints.kt`; its public response and
multi-representation request-body types are top-level declarations whose names are allocated from endpoint inclusion
paths and declaration order. Their fully qualified names depend only on the API binary name, configured package prefix,
and endpoint declarations. They never depend on whether client generation, server generation, or both are selected, or
on configurable client, server, and controller suffixes.

Spring RestClient methods and WebMVC handler methods reference these shared response types directly. A handler may
therefore delegate to a generated client and return the client's result without mapping. Request-body choice types are
also emitted in the shared source even when only WebMVC is selected, so selecting another target later does not change
type ownership or identity. Each target remains independently complete and emits the shared source when selected alone.

Generated artifacts may declare a stable sharing key when their content is intentionally owned by several target
executions. The host writer permits the same path only when every owner declares the same nonblank sharing key, retains
the file while at least one owner still claims it, and continues to reject ordinary cross-execution path collisions.
The shared endpoint-types artifact uses its stable generated package and the API's binary name as that key, so only
executions for the same API share it. Spring targets use
one common generated-sources output directory when configured together, so the shared artifact has one physical path
and both executions claim it without duplicate compiled declarations. In same-module or direct generation, the Maven
host likewise co-owns byte-identical compiled classes; an execution that already owns a shared class may refresh it,
and the class is removed only after every execution releases it. A new cross-execution class collision with different
bytes remains an error.

`tapik-target-spring-restclient` executes already-resolved requests with Spring `RestClient`. The transport accepts a
tapik method, a Spring URI builder function, encoded headers, and an optional encoded body. It returns the raw tapik
status, headers, media type, and bytes for every HTTP response, including error statuses.

Encoded request and response values snapshot byte arrays on construction and return a copy when their bytes are read.
Response header maps and their value lists are structural snapshots.

Request bodies and responses compare encoded byte arrays by content and derive hash codes from that content. Equal
transport values therefore remain equal when their bytes come from different array instances.

The transport does not match outputs or decode values. Generated clients use the endpoint value and its compiled
Kotlin type to perform those operations and fail generation when an endpoint feature is unsupported.

## RestClient generation target

The `spring-restclient` target generates one Kotlin interface and one shared endpoint-types source for each selected API. Interfaces share a
`restClientTransport` property so one implementation may compose multiple API clients, and each interface exposes a
uniquely named property for its concrete API value, which returns the API itself when it is a Kotlin `object`. Every endpoint becomes a default interface method returning its
shared sealed response type. Output alternatives become response variants in declaration order. Exact variants imply their
status, while set, range, and custom variants carry the actual response `Status` selected by the runtime matcher.

Generated response data classes containing byte-array fields compare those fields by content and derive their hash
codes from the byte content.

Fixed output headers are response requirements rather than public response fields. For each selected output, a generated
client encodes the fixed value through its header format and requires the transport response to contain exactly one
value with that encoding. A missing header, a different value, or repeated values fail response decoding.

For the selected status output, generated clients match a received `Content-Type` to body representations using parsed
compatible media types in declaration order. Parameters such as a response charset do not make an otherwise compatible
representation fail. More than one `Content-Type` field value is ambiguous and fails response decoding. A response
without `Content-Type` represents `noBody` only when its bytes are empty and that alternative is declared. A bodyless
output that declares a `Content-Type` header, as generated servers may emit, accepts that header on empty bytes; the
header itself is checked like any other fixed or response-field header. Bytes without `Content-Type`, any other
`Content-Type` on a bodyless-only output, a missing body alternative, or an incompatible media type fail response
decoding. Empty bytes with a compatible `Content-Type` are
passed to the selected format because an empty encoded value may be valid for that format.

Core media-type validation checks syntax but not Spring charset support. Spring parses request media types before
exchange and parses received and declared response media types during compatibility matching, so an unknown charset may
be rejected at either point.

Generated method inputs are derived from the endpoint's compiled Kotlin type through the shared client generation model
described in [Generation](generation.md#client-generation-model). Required path variables, queries, headers, and
request bodies precede optional or defaulted values. Runtime endpoint values supply names, formats,
defaults, media types, matchers, and codecs. Generated code performs URI construction, request encoding, output
matching, and response decoding without creating a second set of endpoint definitions.

WebMVC parameter decoder expressions are rendered structurally from the definition access and an explicit raw-value
expression. Optional and defaulted parameters decode the lambda-local `raw` value without rewriting endpoint IDs,
API inclusion paths, endpoint property access, locations, or any other generated source text.

A remaining path is exposed as `List<String>`. Generated clients encode each element as one URI path segment and
append those segments after the ordinary path template, so a segment cannot accidentally become multiple segments.

RestClient URI assembly preserves literal path segments byte-for-byte, including existing percent escapes and their
case. Path-variable, remaining-path, and query values produced by formats are raw URI data: Spring percent-encodes
them once with UTF-8, including reserved characters. Query names are encoded too. A percent escape supplied as a
parameter value represents literal percent-sign data, unlike an escape in a DSL literal path fragment.
The client's configured URI builder resolves the base URI first; its base path, query, and fragment are retained while
the endpoint path and query values are appended. A shared RestClient helper assembles the encoded components without
re-encoding them. Optional queries are omitted when absent and repeated query values retain declaration/value order.

Generated clients contain only API-specific request construction, output matching, and response construction. Stable
response body and header decoding and fixed-header conformance live once in `tapik-target-spring-restclient`; generated
sources call that runtime support instead of copying private helper functions into every client interface.

An endpoint with one encoded request-body representation exposes its logical Kotlin value directly, preserving the
short call shape for the common case. An endpoint with multiple encoded representations instead exposes a generated
sealed request-body type whose variants are named from the declared media types and each carry that same logical value.
Callers therefore select the representation explicitly and exhaustively, and generated request encoding uses the
format and media type belonging to the selected variant. Variant names are allocated deterministically in body
declaration order. When `noBody` is also declared, the sealed request-body parameter is nullable and defaults to
`null`; `null` sends no body.

Multiple output body representations remain distinguishable by response media type. Unsupported compiled shapes or
endpoint capabilities fail generation with the API and endpoint ID.

`packageName` optionally selects the generated base package; without it, each API's own package is the base.
`clientSuffix` selects the interface-name suffix and defaults to `Client`; a suffix that collides with the shared
endpoint types fails as described in [Generation](generation.md#client-generation-model). Each source artifact follows
the package path and uses the concrete API type name plus that suffix. The stable per-API package below applies to all
generated Kotlin targets.

### Stable generated identity

Every API gets one generated package made of a base package followed by the API's lowercased class name:

- Without `packageName`, the base is the API's own package. API `com.example.api.Books` generates into
  `com.example.api.books`.
- With `packageName`, the base is exactly `packageName`. For the same API, `packageName` `com.anotherexample` generates
  into `com.anotherexample.books`, and `com.example.generated` generates into `com.example.generated.books`. Package
  segments shared with the API package are never repeated or removed: the configured value is the complete base.

That package contains `BooksEndpoints`, `BooksClient`, `BooksServer`, and `BooksGeneratedController`, depending on the
selected targets. Every client target defaults to the `Client` suffix, so two client targets generated for the same API
into the same package need different `clientSuffix` values or packages. An API in the root package without `packageName` uses only its lowercased name, such as `books`.

The appended name comes from the API's JVM binary class name after its package. Each `$`-separated nesting segment
becomes one package segment, so nested API `com.example.Outer$Books` uses `com.example.outer.books`. Every segment is
lowercased with locale-independent rules. A segment that is then a Kotlin keyword, such as `Object` becoming `object`,
is prefixed with `_` (`_object`). Without `packageName`, the API package is used the same way: a segment that is a
Kotlin keyword, such as `object` in `com.example.object.Books`, is prefixed with `_`, giving
`com.example._object.books`. Any segment that is still not a valid Kotlin identifier fails generation with the API
class name.

API display names, selection order, other selected APIs, and build layout do not affect this identity. Generation
from a compiled API dependency and from same-module API sources use exactly the same policy; there is no external
or reserved namespace.

Different APIs may map to the same generated package. Their generated declarations, including the shared endpoint
types, would then clash, so tapik separates or rejects them:

- Within one target execution, two APIs that map to the same package, such as `com.a.Books` and `com.b.Books` under
  one `packageName`, would both generate `BooksEndpoints` and the target's main declaration, such as `BooksClient`.
  The target rejects the request before returning any artifact, with a diagnostic naming both API classes, the
  clashing declarations, and the package. A repeated API class is rejected as a repeat.
- Across executions, a package already claimed by an earlier execution for a different API is a clash. The later
  execution then generates that API into one extra package segment named after its target ID, keeping only ASCII
  letters and digits: `ktor-client` becomes `ktorclient`, `ktor-server` becomes `ktorserver`, `spring-restclient`
  becomes `springrestclient`, `spring-webclient` becomes `springwebclient`, `spring-webmvc` becomes `springwebmvc`,
  `spring-webflux` becomes `springwebflux`, and `java-httpclient` becomes `javahttpclient`. For example, a server for `com.b.Books`
  generated after a client for `com.a.Books` under `packageName` `com.example.generated` uses
  `com.example.generated.books.ktorserver`. The host logs a warning for every separated API naming both API classes
  and both packages, so the move is never silent. Executions for the same API still share its package and endpoint
  types. If the separated package is also claimed by a different API, generation fails and asks for a different
  `packageName`.

The extra segment is added only for a clash; otherwise generated packages never contain a target segment. Only
APIs that clash are separated; other APIs of the same execution keep their packages.

Claims are identified by the shared endpoint-types sharing key, which contains the generated package and the API's
binary name. Hosts pass earlier claims to targets as a map from generated package to API binary name. Gradle generates
its executions in declaration order within one task and passes every earlier execution's claims to later executions.
Maven generates each execution separately and reads the claims of other executions from the ownership manifest of the
same output directory; executions run in build order, so after a clean build both hosts separate the same APIs.
A Maven claim from an earlier build stays in that manifest until its execution releases it, so Maven keeps an already
assigned package until a clean build even if execution order changes. Executions writing to different Maven output
directories do not see each other's claims; generating related APIs into one package requires one output directory,
as for shared endpoint types.

Use a different `packageName` per execution, or rename an API, to choose packages explicitly instead.

Source paths use the generated package and type name. WebMVC registration paths and handler/controller entries use
those same fully qualified names. Equal WebMVC server and controller suffixes are rejected. Different targets must use
distinct suffixes if configured under the same package for the same API. Moving or renaming an API class, changing
`packageName`, or changing a suffix changes its generated public identity and is a source/binary compatibility
change. The naming scheme is part of tapik's compatibility surface.

Local generated declaration names are allocated deterministically in endpoint and output declaration order. A
normalized name collision keeps the first name unchanged and appends `2`, `3`, and so on to later declarations.
Endpoint functions and shared endpoint types use separate namespaces. Original endpoint properties are accessed with their actual Kotlin
names, including backtick-escaped names.

For a composed API, generated clients retain one property for the selected root API and follow each endpoint's
delegated inclusion path to its original definition. Inclusion and endpoint property names form the generated method
and response stem, so `libraryApi.authors.list` becomes `authorsList()` and `AuthorsListResponse`. This keeps equal
endpoint property names from different included APIs meaningful before ordinary collision suffixing is needed.

The Maven integration fixture consumes an API from a separate compiled API artifact, generates its RestClient
client during `generate-sources`, compiles the generated source, and executes a typed request and response through
Spring's mock HTTP server.

## WebClient transport

`tapik-target-spring-webclient` executes already-resolved requests with Spring's non-blocking `WebClient`. Like the
RestClient transport, it accepts a tapik method, a Spring URI builder function, encoded headers, and an optional encoded
body, and it never matches outputs or decodes values. Its `exchange` returns a `Mono` that emits exactly one raw
response, carrying the tapik status, headers, media type, and the complete body bytes, for every HTTP status including
errors. An empty response body is emitted as empty bytes. Nothing is sent until the `Mono` is subscribed, and every
subscription sends the request again, following ordinary `WebClient` semantics. Transport failures are emitted as
error signals unchanged.

Encoded request and response values snapshot their byte arrays and header maps exactly like the RestClient values, and
they compare bytes by content.

## WebClient generation target

The `spring-webclient` target generates one Kotlin interface and one shared endpoint-types source for each selected API,
with the same structure, naming, identity, and response decoding as the `spring-restclient` target. Interfaces share a
`webClientTransport` property so one implementation may compose multiple API clients, expose a uniquely named property
for the concrete API value, which returns the API itself when it is a Kotlin `object`, and declare one default method per endpoint rendered from the shared client generation
model described in [Generation](generation.md#client-generation-model). Method names, parameter names, parameter order,
nullable optional values, defaults, request-body choice types, and response types are therefore identical to the
RestClient client. URI assembly, request encoding, fixed-header conformance, body media-type selection, and response
decoding follow the RestClient rules above.

The target configuration option `coroutines` selects how generated methods expose asynchrony. It is a scalar boolean,
`true` or `false`, and defaults to `true`:

- With `coroutines` enabled, every method is a `suspend` function returning the shared response type. It awaits the
  transport's `Mono` with `awaitSingle` from `kotlinx-coroutines-reactor`, so callers write ordinary sequential Kotlin
  and the application needs that library, as Spring's own coroutine support does. Cancelling the calling coroutine
  cancels the subscription and therefore the exchange.
- With `coroutines` disabled, every method is an ordinary function returning `Mono` of the shared response type. It
  maps the transport's `Mono` through response decoding, so nothing is sent until the result is subscribed and decoding
  failures are emitted as error signals. Generated code does not reference coroutines.

Any other `coroutines` value fails generation. Both modes call the same transport and runtime functions, so switching
modes changes only method signatures and how results are awaited.

Generated clients contain only API-specific request construction, output matching, and response construction. Stable
response decoding and fixed-header conformance live once in `tapik-target-spring-webclient`, which delegates URI
assembly and media-type selection to `tapik-common-spring`. `kotlinx-coroutines-reactor` is an optional dependency of
the runtime artifact so applications using reactive return types do not receive it.

`packageName` optionally selects the base package described in [Stable generated identity](#stable-generated-identity).
`clientSuffix` selects the interface-name suffix and defaults to `Client`; a suffix that collides with the shared endpoint
types fails as for RestClient. Unknown configuration names, non-scalar values, and invalid packages or suffixes fail
before any artifact is returned.

The target has generated-source snapshot specifications for both modes, compiles generated sources against Spring
WebFlux, and executes generated clients in both modes against a stubbed `ExchangeFunction`, checking outgoing methods,
URIs, headers, and bodies, successful responses, declared errors, and unexpected responses. The Maven and Gradle
examples generate a WebClient client from the shared contract, and the host-parity fixture includes default and
explicitly configured `spring-webclient` executions.

## WebMVC generation target

The `spring-webmvc` target generates one public Kotlin handler interface, one internal Spring adapter, and one shared
endpoint-types source for each selected API. The handler interface exposes a uniquely named property for the concrete
API value, which returns the API itself when it is a Kotlin `object`, and a typed abstract handler method returning the corresponding shared response type for every endpoint. It contains no Spring mapping annotations, raw
wire parameters, `ResponseEntity` values, or adapter methods.

The internal adapter is a Spring `@RestController` with constructor injection of the handler interface. Its public
mapping methods use the same allocated endpoint names as the handler methods because the types have separate
namespaces; no `Http` suffix is added. The adapter calls the handler, and the handler's API property supplies every
runtime endpoint value used for decoding and encoding. Injecting the handler by interface keeps ordinary Spring proxies
compatible, while the internal adapter keeps its framework methods out of the consumer's Kotlin API.

This separation is also the server-integration boundary. User implementations depend on the pure typed handler
interface, while wire adaptation and framework annotations belong to generated target-specific controllers. Future
server targets should preserve that boundary and provide their own adapters without requiring application handlers to
adopt framework types or annotations. The WebMVC target emits both types in one source artifact. Its handler interface and adapter
are rendered from the shared server generation model described in [Generation](generation.md#server-generation-model);
the target adds Spring mapping names, Spring parameter binding, and its method restrictions.

Generated Spring adapter methods receive wire values rather than asking Spring to convert endpoint values. They decode
path variables, query parameters, headers, and bodies through the formats attached to the endpoint. A decoder's
`DecodeResult.Failure` and fixed-header mismatches produce `400 Bad Request`. Exceptions thrown directly by custom
decoders propagate through Spring. `CONNECT` and `QUERY` fail generation because Spring WebMVC cannot map them.

A remaining path uses Spring's terminal `{*name}` mapping and is exposed to handlers as `List<String>`. Its one-or-more
and segment-shape rules are decoded through the format attached to `RemainingPath`, like every ordinary path value.

Repeated query parameters preserve raw query occurrences independently of Spring conversion rules. A request containing
`?tag=a,b` decodes from the single value `"a,b"`, while `?tag=a&tag=b` decodes from the two values `"a"` and `"b"`.

Request body alternatives are selected by a compatible request `Content-Type` in declaration order. Every encoded
alternative remains supported; an unmatched content type produces `415 Unsupported Media Type`. When `noBody` is an
alternative, an absent request body is decoded as `null`.

Request media types are matched with the shared rules in [HTTP media types](media-types.md#content-negotiation), so an
incoming `Content-Type` with a charset the JVM does not support is treated as incompatible. An unknown charset in a
declared response body can still fail when Spring constructs the response.

Generated mapping methods encode handler responses through the selected output definition and return Spring
`ResponseEntity<ByteArray>`. Every selected output containing a body is negotiated against the request's `Accept`
values, including outputs with only one representation, using the shared response-selection rules in
[HTTP media types](media-types.md#content-negotiation). No selected representation, including an invalid `Accept`
header, produces `406 Not Acceptable`. A response with a body adds `Accept` to `Vary` with the shared
[Vary rule](media-types.md#vary), considering declared output headers; Spring merges the result with `Vary` values
already on the servlet response.

An output selected without a body is not constrained by `Accept`. When any endpoint output can be bodyless, its Spring
mapping omits an aggregate `produces` condition so routing cannot reject a request before the handler selects that
output. Exact response variants imply their status. Set, range, and custom response variants require handlers to
supply a `Status`; the generated adapter validates it with the endpoint's matcher before returning it. Headers come
from the selected response variant and endpoint definition.

A defaulted output header is exposed as a nullable response field defaulting to `null`. When a handler leaves that
field unset, the mapping method encodes the default carried by the endpoint definition.

Generated adapters contain only API-specific Spring mappings and handler adaptation. Stable request decoding, request
media-type matching, HTTP error construction, and `ResponseEntity` construction live once in
`tapik-target-spring-webmvc`; generated adapters call that runtime support instead of repeating private helpers in every
controller.

Spring WebMVC derives `Content-Type` from the selected response body representation and owns `Content-Length` for the
encoded response bytes. Generation fails when an output that can carry a body also declares `Content-Type`, or when any
output declares `Content-Length`; header names are compared case-insensitively. A bodyless output may declare
`Content-Type`, which is emitted as an ordinary endpoint header.

`packageName` optionally selects the base package described in [Stable generated identity](#stable-generated-identity).
`serverSuffix` selects the handler-interface suffix and defaults to `Server`. `controllerSuffix` selects the internal
generated-controller suffix and defaults to `GeneratedController`, producing pairs such as `BooksServer` and
`BooksGeneratedController`. Users may name their implementation independently; a `Handler` suffix, such as
`BooksHandler`, is the conventional arrangement.

WebMVC uses the same deterministic declaration-name allocation as RestClient. Handler methods share one interface
namespace, adapter mappings share a separate adapter namespace, and shared endpoint types retain their own namespace.
Composed handlers also use the root API property and inclusion-path naming defined for RestClient, while generated
adapters decode and encode through the original nested endpoint values.
Top-level handler and adapter names, artifact paths, and registration resources follow the stable per-API identity
policy above, not local numeric disambiguation.

### Adapter registration

The runtime WebMVC artifact provides `@EnableTapikWebMvc` for plain Spring applications. Adding it to one application
configuration registers only adapters listed by generated tapik WebMVC registration resources, so it neither scans
arbitrary packages nor reflects over API classes. It registers tapik adapters only; configuring Spring MVC itself
remains the application's responsibility.

Spring Boot applications need no annotation or user configuration. The runtime artifact contributes one public Boot
auto-configuration entry that applies `@EnableTapikWebMvc` and therefore uses the same generated descriptors and
selection behavior as plain Spring. The Boot dependency is optional for the runtime artifact so plain Spring consumers
do not receive Boot transitively.

Each generated descriptor names both its pure handler interface and generated adapter. tapik always registers one
canonical adapter bean definition per descriptor and delegates handler resolution to Spring's ordinary constructor
injection. Spring therefore applies its complete dependency-candidate behavior: one compatible bean is injected,
`@Primary` and any configured candidate resolver disambiguate multiple beans, and missing or unresolved ambiguous
dependencies fail application-context startup with Spring's standard dependency diagnostic naming the adapter and
handler types. tapik does not implement a parallel handler-selection algorithm. This fail-fast behavior applies equally
to explicit `@EnableTapikWebMvc` registration and Spring Boot auto-configuration, including when generated packages are
outside the application's component-scan tree.

A single user bean may implement several generated handler interfaces and receives one adapter for each interface. If
an adapter's generated package is inside the application's component-scan tree, tapik replaces the implicitly scanned
definition with its canonical descriptor-based definition so each mapping is registered once and the same handler
selection rules still apply.

The target emits one source and one uniquely named registration resource per API. Resource identity includes the
generated adapter's qualified name, and registration order is canonical by that name. The Maven host packages generated
runtime resources in addition to compiling generated source. Users provide only ordinary Spring beans implementing the
handler interfaces; they do not write per-API adapter configuration.

The Maven integration fixture consumes an API from a separate compiled API artifact, generates its WebMVC
handler, adapter, and registration resource during `generate-sources`, and compiles an implementation of the generated
interface. Boot and plain Spring application contexts discover the same adapters and serve typed responses through
Spring's mock MVC runtime without per-API adapter configuration.

## WebFlux generation target

The `spring-webflux` target generates one public Kotlin handler interface, one internal Spring adapter, one shared
endpoint-types source, and one registration resource for each selected API, with the same structure, naming, identity,
request decoding, content negotiation, response encoding, and generation failures as the `spring-webmvc` target. The
handler interface stays free of Spring annotations and wire types; the internal `@RestController` adapter receives wire
values through Spring WebFlux's annotated-controller binding, decodes them through the endpoint's formats, calls the
handler, and returns `ResponseEntity<ByteArray>` built from the selected output. `CONNECT` and `QUERY` fail generation
because Spring WebFlux cannot map them, and outputs that declare `Content-Length`, or `Content-Type` alongside a body,
fail as for WebMVC.

The target configuration option `coroutines` selects how handlers and adapters expose asynchrony, with the same values
and default as the [WebClient target](#webclient-generation-target):

- With `coroutines` enabled, every handler method is a `suspend` function returning the shared response type, and every
  adapter mapping is a `suspend` function returning `ResponseEntity<ByteArray>`. Spring WebFlux bridges them to Reactor
  itself, so the application needs `kotlinx-coroutines-reactor` as Spring's own coroutine support does.
- With `coroutines` disabled, every handler method is an ordinary function returning `Mono` of the shared response type,
  and every adapter mapping returns `Mono<ResponseEntity<ByteArray>>`. The adapter decodes request values before calling
  the handler and maps the handler's `Mono` through response encoding, so encoding failures and `406 Not Acceptable`
  are emitted as error signals. Generated code does not reference coroutines.

Any other `coroutines` value fails generation. Both modes share request decoding, error construction, and response
construction, so switching modes changes only method signatures and how results are awaited. Request bodies are read
completely into a byte array before decoding, like WebMVC; the target does not stream request or response bodies.

Stable request decoding, HTTP error construction, and `ResponseEntity` construction live once in
`tapik-target-spring-webflux`. `kotlinx-coroutines-reactor` is an optional dependency of the runtime artifact so
applications using reactive return types do not receive it.

`packageName`, `serverSuffix`, and `controllerSuffix` behave as for WebMVC, with the same defaults, and the extra
package segment used for cross-execution separation is `springwebflux`. Unknown configuration names, non-scalar values,
and invalid packages or suffixes fail before any artifact is returned.

Generated adapters are registered exactly as WebMVC adapters are, from resources below
`META-INF/tapik/spring/webflux/`. The runtime artifact provides `@EnableTapikWebFlux` for plain Spring applications and
one Spring Boot auto-configuration entry that applies it, with the same canonical-bean, fail-fast handler resolution,
and component-scan replacement rules described in [Adapter registration](#adapter-registration). Registration reads
only the descriptors of its own integration, so WebMVC and WebFlux adapters never register one another. The registrar
and descriptor loading are shared by both server targets in `tapik-common-spring`, which configures neither Spring MVC
nor Spring WebFlux itself.

The target has generated-source snapshot specifications for both modes, compiles generated sources against Spring
WebFlux, and serves generated adapters in both modes through `WebTestClient`, checking request decoding, defaults,
repeated queries, `400`, `406`, and `415` failures, response headers and bodies, and declared errors. The host-parity
fixture includes default and explicitly configured `spring-webflux` executions.

## Target runtime conformance

The Maven integration fixture is the shared black-box conformance boundary for generated Spring clients and servers.
One compiled API dependency supplies both generated targets so their protocol behavior is exercised from the same
endpoint values rather than from target-specific copies. Generated-source snapshots remain useful structural tests,
but they do not replace requests and responses executed through Spring's mock HTTP transports.

The conformance API's create endpoint verifies an encoded JSON request body, a successful body response with a
required `Location` header, and a bodyless error alternative. RestClient tests assert the complete request and decode
both response alternatives. MockMVC tests assert successful response encoding, malformed-body rejection as `400 Bad
Request`, unsupported request media rejection as `415 Unsupported Media Type`, required response-header encoding, and
the bodyless error response.

The list operation verifies optional and defaulted query inputs, a fixed request header, and a fixed response header.
RestClient must supply defaulted and fixed values when callers omit them. WebMVC must supply defaults to implementations,
reject malformed scalar values and mismatched fixed values as `400 Bad Request`, and emit fixed response headers.
