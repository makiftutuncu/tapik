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

    /** List books */
    public suspend fun list(xRequestId: UUID, page: Int = booksApi.list.uri.queries._1.presence.value): ListResponse
}

public fun Route.booksRoutes(handler: BooksServer) { ... }
```

The handler interface follows the server-integration boundary in [Spring integrations](spring.md): it exposes a
uniquely named property for the concrete API value and one abstract handler method per endpoint returning the shared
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

Generated packages follow the stable per-API identity policy in [Spring integrations](spring.md). `packageName` selects
the package prefix and defaults to `dev.akif.tapik.generated`. `serverSuffix` selects the handler-interface suffix and
defaults to `Server`. `routesSuffix` selects the route-function suffix and defaults to `Routes`. Both suffixes must be
valid Kotlin identifiers. Unknown configuration names, non-scalar values, invalid packages or suffixes, an API type
name that is not a Kotlin identifier, and a request that repeats an API class fail before any artifact is returned.
A `serverSuffix` that gives the handler interface the same source path or declaration name as a shared endpoint type
fails with a diagnostic naming `serverSuffix` and the conflicting declaration.
The source artifact path is the generated package path followed by the handler interface name and `.kt`. The target
emits no registration resources, because the application installs routes explicitly.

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

## Documentation

The documentation site describes adding the dependency, configuring the Maven and Gradle executions, implementing the
handler interface, and installing the generated routes in a Ktor application.
