# Ktor integration specification

## Ktor server generation target

The `ktor-server` target lets a Kotlin application serve a tapik API with Ktor. For each selected API it generates one
public Kotlin source and one shared endpoint-types source. The application supplies suspending handlers, chooses the
Ktor engine, and installs the generated routes into an existing Ktor routing tree. tapik does not start servers,
select engines, or install Ktor plugins.

`tapik-target-ktor-server` contains both the generation target and the stable runtime support called by generated
routes. It depends on `tapik-common-server` and Ktor's server core API only; engines, `ContentNegotiation`,
`StatusPages`, and other plugins remain application choices. The Ktor dependency is optional: generation never loads
Ktor classes, so build hosts do not resolve Ktor, and the application's own engine dependency supplies the Ktor version
that generated routes compile and run against.

### Generated declarations

The generated source contains a pure handler interface and one route-installation function:

```kotlin
public interface BooksServer {
    public val booksApi: Books
        get() = Books

    /** List books */
    public suspend fun list(xRequestId: UUID, page: Int = booksApi.list.uri.queries._1.presence.value): ListResponse
}

public fun Route.booksRoutes(handler: BooksServer) { ... }
```

The handler interface follows the server-integration boundary in [Spring integrations](spring.md): it exposes a
uniquely named property for the concrete API value, which returns the API itself when it is a Kotlin `object`, and one abstract handler method per endpoint returning the shared
response type. Handler methods are `suspend` functions. The interface references no Ktor type, raw wire parameter, or
call object. The handler interface is rendered from the shared server generation model described in
[Generation](generation.md#server-generation-model), so handler method names, parameter names, parameter order, nullable
optional values, and defaults are identical to the WebMVC handler. Required path variables, queries, headers, and
request bodies precede optional or defaulted values.

The route-installation function is a public extension on Ktor's `Route`. It registers every endpoint of the API under
the receiving route in endpoint declaration order, using the endpoint's method and path template. An endpoint whose
path is the root registers its method directly on the receiving route, without a trailing-slash selector, so a root
endpoint installed beneath `route("/api")` serves `/api`. Applications call
it inside `routing { ... }` or beneath any existing `route(...)` block; the generated function never repeats or asks
for paths or methods. The function name is the API type name with its first character lowercased, followed by
`routesSuffix`. Installing the same function twice under the same route follows Ktor's ordinary duplicate-route
behavior.

Generated routes read every runtime endpoint value (names, formats, defaults, media types, matchers, and codecs) through
the handler's API property, so no endpoint definition is duplicated into generated code.

### Shared endpoint types and identity

The target emits the same target-neutral `<Api>Endpoints.kt` source as the Spring targets, with the same package,
declaration names, and sharing key. Selecting `ktor-server` alone, or together with `spring-restclient`, therefore
produces identical response and request-body types. A Ktor handler may delegate to a generated RestClient client and
return its result without mapping.

Generated packages follow the stable per-API identity policy in
[Spring integrations](spring.md#stable-generated-identity). `packageName` optionally selects the base package; without
it, the API's own package is the base. `serverSuffix` selects the handler-interface suffix and defaults to `Server`.
`routesSuffix` selects the route-function suffix and defaults to `Routes`. Both suffixes must be valid Kotlin
identifiers. Unknown configuration names, non-scalar values, invalid packages or suffixes, an API type name that is not
a Kotlin identifier, and two APIs that map to the same generated package fail before any artifact is returned. A
`serverSuffix` that gives the handler interface the same source path or declaration name as a shared endpoint type fails
with a diagnostic naming `serverSuffix` and the conflicting declaration. The source artifact path is the generated
package path followed by the handler interface name and `.kt`. The target emits no registration resources, because the
application installs routes explicitly.

Local declaration names are allocated with the shared deterministic rules. Handler methods and shared endpoint types
use separate namespaces. Composed APIs keep one property for the root API and follow each endpoint's inclusion path,
as for the Spring targets.

### Request decoding

Generated routes pass raw wire values to the formats attached to the endpoint.

- Path variables use Ktor route parameters and are read from the route's path parameters only, so a query
  parameter with the same name never replaces a captured path value. Each path value is captured under a synthetic,
  indexed key such as `{tapik.path1}` rather than its declared name, because Ktor merges the captures of the whole route
  chain by case-insensitive name: a capture of an enclosing route such as `route("/groups/{id}")` therefore never
  reaches a handler's `id`, and declared names such as `*id`, `rest...`, or `id` beside `ID` keep their ordinary
  meaning. A remaining path uses a terminal tailcard such as `{tapik.path2...}` and is exposed to handlers as
  `List<String>`. Ktor decodes each captured segment, so an empty captured
  segment or one containing an encoded `/` produces `400 Bad Request`; the remaining segments are joined and decoded
  through the format attached to `RemainingPath`, which keeps its one-or-more and segment-shape rules.
- Query parameters are read from raw occurrences of the request query string in declaration order. Query names compare
  case-sensitively, as in the endpoint definition, so `id` and `ID` are distinct parameters. `?tag=a,b` decodes from the single value
  `"a,b"`, while `?tag=a&tag=b` decodes from the two values `"a"` and `"b"`. Absent optional queries are `null`, and
  absent defaulted queries use the definition default.
- Headers compare names case-insensitively. Absent optional headers are `null`, absent defaulted headers use the
  definition default, and a fixed request header must occur exactly once with exactly the value its format encodes
  from the fixed value.
- Request body alternatives are selected by a compatible request `Content-Type` in declaration order using the shared
  matching rule in [HTTP media types](media-types.md#content-negotiation). When `noBody` is an alternative, a request
  without `Content-Type` and with empty bytes is decoded as `null`. More than one `Content-Type` field value is
  ambiguous and produces `415 Unsupported Media Type`. Bodies are read as bytes; Ktor content-negotiation converters
  are not involved.

Path variables, queries, and headers are decoded before the body. The body is read only after its `Content-Type`
selects an alternative, so a request rejected with `400` or `415` is not buffered; an absent `Content-Type` on an
endpoint accepting `noBody` checks for emptiness without buffering a nonempty body.

A missing required value, a decoder's `DecodeResult.Failure`, or a fixed-header mismatch produces `400 Bad Request`.
An encoded body whose `Content-Type` is missing or matches no alternative produces `415 Unsupported Media Type`.
Exceptions thrown directly by custom decoders propagate to Ktor unchanged.

### Response encoding

Generated routes encode the handler's response through the selected output definition. Exact response variants imply
their status. Set, range, and custom variants carry a `Status`; the route validates it with the endpoint's matcher
before responding, and an invalid status fails with an exception that Ktor handles as an application error.

Headers come from the selected response variant and endpoint definition. Fixed output headers are encoded from the
definition. A defaulted output header is a nullable response field defaulting to `null`; when unset, the route encodes
the definition default.

Every selected output containing a body is negotiated against the request's `Accept` values, combining every `Accept`
field line in received order, with the shared
response-selection rules in [HTTP media types](media-types.md#content-negotiation). No selected representation,
including an invalid `Accept` header, produces `406 Not Acceptable`. An output selected without a body is not
constrained by `Accept`. A response with a body adds `Accept` to `Vary` with the shared
[Vary rule](media-types.md#vary), considering declared output headers and values already set on the Ktor response.

Ktor derives `Content-Type` from the selected body representation and owns `Content-Length`. Generation fails when an
output that can carry a body also declares `Content-Type`, or when any output declares `Content-Length`; header names
compare case-insensitively. A bodyless output may declare `Content-Type`, which is emitted as an ordinary header.

### Error responses

The `400`, `406`, and `415` responses above are written by the generated route with a short `text/plain` message naming
the endpoint ID and the failing input. They do not require `StatusPages`. Runtime support throws a dedicated public
exception carrying the status and message, and generated routes translate only that exception into a response, so
applications that install `StatusPages` still observe their own handlers for every other exception.

### Methods

Every tapik method, including `CONNECT` and `QUERY`, is registered with a Ktor `HttpMethod` of the same name. Whether a
particular engine delivers such a request is an engine concern outside tapik.

### Unsupported endpoint shapes

Unsupported compiled shapes or endpoint capabilities fail generation. Each diagnostic names the API and endpoint ID and
states the reason, for example a body output declaring `Content-Type`. Besides the checks shared by every server
target, an output declaring `Transfer-Encoding` or `Upgrade` fails generation, because Ktor manages those response
headers and rejects them at runtime. Path segments that Ktor's route-path syntax would reinterpret also fail
generation: a literal segment that is `*` or percent-decodes to `*` (such as `%2A`), contains both `{` and `}`, or has
an invalid percent-encoding. Two endpoints of one API with the same method and route shape also fail generation, naming
both endpoints, because Ktor runs only the first matching handler and query or header declarations do not distinguish
routes. Route shapes compare percent-decoded literal segments and treat every path variable alike, so
`GET /items/{id}` and `GET /items/{name}` conflict.

### Runtime support

Generated routes contain only API-specific route registration, handler adaptation, and output selection. Error
responses and response writing live once in `tapik-target-ktor-server`. Request value decoding, request media-type
matching, and response negotiation come from `tapik-common-server`, so the Ktor artifact has no Spring dependency and
reports decoding failures with the same messages as the Spring targets. Future Ktor modules use the same shared
functions.

A missing required path variable, query parameter, header, or fixed header produces `400 Bad Request` with a message
naming the endpoint ID, the input kind, and its wire name.

## Ktor client generation target

The `ktor-client` target lets Kotlin code call a tapik API through typed suspending functions backed by a Ktor
`HttpClient`. For each selected API it generates one public Kotlin source and one shared endpoint-types source. The
caller supplies the `HttpClient` and owns its engine, configuration, base URL, and lifetime. tapik never creates, closes,
or installs plugins into the client.

`tapik-target-ktor-client` contains both the generation target and the stable runtime support called by generated
clients. It depends on `tapik-common-client` for the client generation model, on `tapik-common-server` for the shared
media-type compatibility rule, and on Ktor's client core API only. Like the server target, its Ktor dependency is
optional: generation never loads Ktor classes, and the application's own engine dependency supplies the Ktor version.

### Generated declarations

The generated source contains one client interface:

```kotlin
public interface BooksClient {
    public val booksApi: Books
        get() = Books

    public val httpClient: HttpClient

    /** List books */
    public suspend fun list(
        xRequestId: UUID,
        page: Int = booksApi.list.uri.queries._1.presence.value,
        authorId: List<AuthorId>? = null
    ): ListResponse { ... }
}
```

The interface exposes a uniquely named property for the concrete API value, which returns the API itself when it is a Kotlin `object`, an `httpClient` property shared by every
generated Ktor client so one implementation may compose several API clients, and one default `suspend` method per
endpoint returning the shared response type. Methods are rendered from the shared client generation model described in
[Generation](generation.md#client-generation-model), so method names, parameter names, parameter order, nullable
optional values, defaults, and request-body choice types are identical to the Spring RestClient client.

Generated methods read every runtime endpoint value (method, URI, names, formats, defaults, media types, and matchers)
through the API property, so no endpoint definition is duplicated into generated code.

### Shared endpoint types and identity

The target emits the same target-neutral `<Api>Endpoints.kt` source and sharing key as the other targets, so a Ktor
client and a Ktor or WebMVC server generated from the same API exchange identical response types. A Ktor server handler
may delegate to a generated Ktor client and return its result without mapping.

Generated packages follow the stable per-API identity policy in
[Spring integrations](spring.md#stable-generated-identity). `packageName` optionally selects the base package; without
it, the API's own package is the base. `clientSuffix` selects the interface suffix and defaults to `Client`; it must be
a valid Kotlin identifier. Generating next to Spring RestClient for the same API under the same package therefore
requires a different suffix or package. Unknown configuration names, non-scalar values, invalid packages or suffixes, an
API type name that is not a Kotlin identifier, and two APIs that map to the same generated package fail before any
artifact is returned. The source artifact path is the generated package path followed by the interface name and `.kt`.

### Request encoding

- The request URL is relative and is resolved against the client's configured default request, such as Ktor's
  `defaultRequest { url("https://example.com/api/") }`, following ordinary URL resolution: a base URL ending with `/`
  keeps its path. Literal path segments are sent byte-for-byte, including existing percent escapes.
- Path-variable, remaining-path, and query values produced by formats are raw data, percent-encoded once by Ktor. A path
  value never becomes several segments; a remaining path contributes one segment per element.
- Optional queries are omitted when absent and repeated query values keep their order. Ktor's URL parameters compare
  names case-insensitively, including when `defaultRequest` merges the base URL, so an endpoint declaring query names
  that differ only by case, such as `id` and `ID`, fails generation rather than sending them under one name. Optional headers are omitted
  when absent, defaulted values are encoded from the definition default when callers omit them, and fixed request
  headers are always encoded from the definition.
- A request body is encoded by the format of the selected representation and sent as raw bytes with that
  representation's media type as `Content-Type`. Ktor content-negotiation converters are not involved. A bodyless
  request sends no content.
- Every request disables Ktor's `expectSuccess` so declared error statuses reach response decoding.

### Response decoding

The response bytes are read completely. Outputs are tried in declaration order and the first whose status matcher
accepts the response status is decoded. For that output the generated client:

- requires each fixed output header to occur exactly once with its encoded fixed value;
- selects a body representation with the rule shared by the RestClient client: a received `Content-Type` is matched to
  declared representations in declaration order with the compatibility rule in
  [HTTP media types](media-types.md#compatibility), so parameters such as a charset do not prevent a match. More than
  one `Content-Type` field value is ambiguous and does not conform. A response
  without `Content-Type` represents `noBody` only when its bytes are empty and that alternative is declared. A bodyless
  output that declares a `Content-Type` header, which the generated server emits on empty content, accepts it on empty
  bytes and checks it like any other declared header. Empty bytes with a compatible `Content-Type` are passed to the
  selected format;
- decodes required, optional, and defaulted response headers, comparing names case-insensitively. A missing optional
  header is `null` and a missing defaulted header uses the definition default;
- returns the response variant, carrying the received `Status` for set, range, and custom matchers.

A declared error status therefore produces an ordinary response variant. A status that no output accepts, or a response
whose headers or body do not conform to the selected output, including a format's `DecodeResult.Failure`, throws
`UnexpectedResponseException`. The exception carries the endpoint ID and the complete received response, so callers can
tell undeclared responses apart from declared errors. Exceptions thrown directly by custom decoders, and Ktor transport
failures, propagate unchanged.

### Methods

Every tapik method, including `CONNECT` and `QUERY`, is sent with a Ktor `HttpMethod` of the same name. Whether an
engine can send such a request is an engine concern outside tapik.

### Unsupported endpoint shapes

Unsupported compiled shapes or endpoint capabilities fail generation. Each diagnostic names the API and endpoint ID and
states the reason. Besides the checks shared by every client target, a request header declaring `Content-Length`,
`Transfer-Encoding`, or `Upgrade` fails generation because Ktor manages and rejects them. A request header declaring
`Content-Type` fails generation when the endpoint declares an encoded request body, whose representation supplies it;
on a bodyless request it is sent as the content type of empty content. Header names compare case-insensitively.

### Runtime support

Generated clients contain only API-specific request construction, output selection, and response construction. Request
execution, response capture, fixed-header conformance, body media-type selection, and response decoding live once in
`tapik-target-ktor-client`. The captured response snapshots its header map, header-value lists, and bytes on
construction and returns a copy of its bytes on access.

## Verification

The target has generated-source snapshot specifications, compiles generated sources against Ktor, and exercises
generated routes with Ktor's `testApplication`.

The Ktor example consumes `tapik-example-contract`, generates its routes with Maven during `generate-sources`, and
implements the generated handler interfaces. Its `testApplication` specifications check a successful typed request
and response, invalid input rejected as `400 Bad Request`, and a declared error response with its status, headers, and
body. The Gradle example generates the same API with `ktorServer`, compiles a handler, and runs the same three checks.
The host-parity fixture includes a `ktor-server` execution so Maven and Gradle produce byte-identical sources.

The Gradle DSL adds a `ktorServer` built-in target method, with dedicated `packageName`, `serverSuffix`, and
`routesSuffix` properties and the same execution-name rules as the Spring methods.

The client target has a generated-source snapshot specification, compiles generated sources against Ktor, and exercises
generated clients with Ktor's `MockEngine`, checking outgoing methods, URLs, headers, and bodies, successful responses,
declared errors, and unexpected responses. A conformance specification generates the client and the server from the
same API and calls the generated routes through the generated client inside Ktor's `testApplication`.

The Ktor example also generates its client with Maven during `generate-sources` and checks it with `MockEngine`. The
Gradle example generates the same client with `ktorClient`. The host-parity fixture includes `ktor-client` executions.
The Gradle DSL adds a `ktorClient` built-in target method with `packageName` and `clientSuffix` properties.

## Documentation

The documentation site describes adding the dependency, configuring the Maven and Gradle executions, implementing the
handler interface, and installing the generated routes in a Ktor application.
It also describes generating the Ktor client, supplying and configuring the `HttpClient`, calling
generated methods, and handling declared errors and `UnexpectedResponseException`.
