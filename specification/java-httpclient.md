# Java HttpClient integration specification

## Purpose

The `java-httpclient` target lets Kotlin code call a tapik API without an HTTP framework. Generated clients send
requests with the JDK's `java.net.http.HttpClient`, so an application needs only tapik, its format integration, and the
JDK. `tapik-target-java-httpclient` is an independently consumable artifact because its runtime support must not bring
Spring or Ktor onto an application's classpath.

The artifact contains both the generation target and the stable runtime support called by generated clients. It
depends on `tapik-core`, on `tapik-common-client` for the client generation model, and on `tapik-common-server` for the
shared media-type compatibility rule. `tapik-common-plugin` is optional, as for the other targets. It has no other
runtime dependency.

## Generated declarations

For each selected API the target generates one public Kotlin source and one shared endpoint-types source. The source
contains one client interface:

```kotlin
public interface BooksClient {
    public val booksApi: Books
        get() = Books

    public val javaHttpClientTransport: JavaHttpClientTransport

    /** List books */
    public fun list(
        xRequestId: UUID,
        page: Int = booksApi.list.uri.queries._1.presence.value,
        authorId: List<AuthorId>? = null
    ): ListResponse { ... }
}
```

The interface exposes a uniquely named property for the concrete API value, which returns the API itself when it is a Kotlin `object`, a `javaHttpClientTransport` property shared
by every generated Java HttpClient client so one implementation may compose several API clients, and one default
method per endpoint returning the shared response type. Methods are blocking: they return once the complete response
has been received and decoded. They are rendered from the shared client generation model described in
[Generation](generation.md#client-generation-model), so method names, parameter names, parameter order, nullable optional
values, defaults, and request-body choice types are identical to the other client targets. Generated methods read every
runtime endpoint value through the API property and reach the transport through `this`.

The target emits the same target-neutral `<Api>Endpoints.kt` source and sharing key as the other targets, so a Java
HttpClient client and any generated server for the same API exchange identical response types.

Generated packages follow the stable per-API identity policy in
[Spring integrations](spring.md#stable-generated-identity). `packageName` optionally selects the base package; without
it, the API's own package is the base. `clientSuffix` selects the interface suffix and defaults to `Client`; it must be a
valid Kotlin identifier, and a suffix that collides with the shared endpoint types fails. Unknown configuration names,
non-scalar values, invalid packages or suffixes, an API type name that is not a Kotlin identifier, and two APIs that map
to the same generated package fail before any artifact is returned.

## Transport

`JavaHttpClientTransport` holds a caller-owned `HttpClient`, a base URI, and an optional request customizer. The caller
owns the client's executor, timeouts, redirect and proxy policy, authentication, TLS configuration, and lifetime; tapik
never creates or closes it. The customizer receives every `HttpRequest.Builder` after tapik has set the method, URI,
endpoint headers, and body, so applications can add authorization headers or a per-request timeout in one place. A
header the customizer sets in addition to an endpoint header is sent as another value.

`exchange` sends one encoded request with `HttpClient.send`, reads the complete response body as bytes, and returns the
status, headers, and bytes for every status, including errors. It does not match outputs or decode values. Transport
failures, such as `IOException` and `InterruptedException`, propagate unchanged.

## Request encoding

- The base URI's scheme, authority, path, and query are retained. The endpoint's path is appended below the base path,
  so a base URI `https://example.com/api` and `https://example.com/api/` both send `/api/books` for `/books`. Endpoint
  queries follow any base query. A base URI fragment is not sent.
- Literal path segments are sent byte-for-byte, including existing percent escapes and their case.
- Path-variable, remaining-path, and query values produced by formats, and query names, are raw data. Each is
  percent-encoded once as UTF-8, keeping only RFC 3986 unreserved characters (`A`-`Z`, `a`-`z`, `0`-`9`, `-`, `.`, `_`,
  and `~`), so a space becomes `%20` and reserved characters such as `/`, `?`, `&`, and `=` are always escaped. A path
  value never becomes several segments; a remaining path contributes one segment per element.
- Optional queries are omitted when absent, and repeated query values keep their order.
- Optional headers are omitted when absent, defaulted values are encoded from the definition default when callers omit
  them, and fixed request headers are always encoded from the definition.
- A request body is encoded by the format of the selected representation and sent with that representation's media
  type as `Content-Type`. A bodyless request sends no content; a `Content-Type` header declared on it is sent as an
  ordinary header.

## Response decoding

Response decoding follows the Ktor client rules in [Ktor integration](ktor.md#response-decoding): outputs are tried in
declaration order, fixed output headers must occur exactly once with their encoded value, body representations are
selected by the shared media-type compatibility rule, response headers are compared case-insensitively, and set, range,
and custom matchers carry the received `Status`.

A declared error status produces an ordinary response variant. A status that no output accepts, or a response whose
headers or body do not conform to the selected output, including a format's `DecodeResult.Failure`, throws
`UnexpectedResponseException` from `tapik-target-java-httpclient`. The exception carries the endpoint ID and the complete
received response. Exceptions thrown directly by custom decoders propagate unchanged.

## Unsupported endpoint shapes

Besides the checks shared by every client target, generation fails with the API and endpoint ID when:

- the endpoint uses `CONNECT`, which `HttpClient` cannot send as an ordinary request;
- a request header is one `HttpClient` manages and rejects: `Connection`, `Content-Length`, `Expect`, `Host`, or
  `Upgrade`;
- a request header declares `Content-Type` while the endpoint declares an encoded request body, whose representation
  supplies it.

Header names compare case-insensitively. Every other tapik method, including `QUERY`, is sent with its name.

## Runtime support

Generated clients contain only API-specific request construction, output selection, and response construction. URI
assembly, request execution, response capture, fixed-header conformance, body media-type selection, and response
decoding live once in `tapik-target-java-httpclient`. The captured response snapshots its header map, header-value
lists, and bytes on construction and returns a copy of its bytes on access.

## Configuration

The Gradle DSL adds a `javaHttpClient` built-in target method with `packageName` and `clientSuffix` properties and the
same execution-name rules as the other built-in methods. Maven passes the same options through `targetConfiguration`.

## Verification

The target has a generated-source snapshot specification and compiles generated sources. Runtime specifications run
generated clients against the JDK's built-in HTTP server, checking outgoing methods, URIs, headers, and bodies,
successful responses, declared errors, unexpected responses, and base-URI handling. The Maven and Gradle examples
generate a Java HttpClient client from the shared contract, and the host-parity fixture includes default and explicitly
configured `java-httpclient` executions.
