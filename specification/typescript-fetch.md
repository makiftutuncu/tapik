# TypeScript fetch integration specification

## Purpose

The `typescript-fetch` target lets a browser or Node.js frontend call a tapik API with typed requests and responses.
It generates TypeScript sources that use the standard `fetch` API, so a frontend needs no HTTP library and no tapik
package. `tapik-target-typescript-fetch` is an independently consumable artifact because it is the only target whose
output is not Kotlin and whose generated code must not depend on any JVM runtime.

The artifact contains only the generation target. It depends on `tapik-core-jvm` and on `tapik-common-client` for the client
generation model, so request field names match the parameter names of every Kotlin client target. Generated TypeScript
carries its own small runtime instead of importing an npm package, so no package has to be published or installed.

## Output layout

Generated files are plain TypeScript ES modules intended to be compiled by the consuming frontend's own build. A host
points the execution at a directory inside the frontend project, and the frontend imports the generated `index.ts` by
relative path or through a path alias. The directory contains:

- `models.ts`: one exported type for every named schema reached by a selected API;
- one file per selected API, named after the API's simple name in lower case, such as `books.ts`, with the API's
  request and response types, its client interface, and its fetch implementation;
- `runtime.ts`: the request and response helpers the clients share;
- `index.ts`: re-exports every model, client, and public runtime declaration.

Imports between generated files use relative specifiers ending in `.js`, which TypeScript resolves to the `.ts` sources
under both `bundler` and `NodeNext` module resolution, and which bundlers such as Vite, webpack, and esbuild resolve the
same way. Type-only imports use `import type`. Generated code uses only erasable TypeScript syntax: no `enum`,
`namespace`, or constructor parameter properties. It therefore also runs unchanged under Node.js type stripping and is
compatible with `verbatimModuleSyntax` and `erasableSyntaxOnly`.

Every generated file starts with a comment marking it as generated. Every artifact has the host-neutral `EXTERNAL` kind
described in [Generation](generation.md#external-artifacts): it is written to the execution's output directory and
never becomes a Kotlin source or resource of the host project.

## Models

Schemas map to TypeScript types by their wire shape:

| Schema | TypeScript |
| --- | --- |
| `STRING` scalar, with any format | `string` |
| `INTEGER` or `NUMBER` scalar | `number` |
| `BOOLEAN` scalar | `boolean` |
| enum | union of its string values |
| array | `T[]` |
| map with string keys | `Record<string, T>` |
| map with enum keys | `Partial<Record<K, T>>` |
| nullable | `T \| null` |
| object | an object type; required properties are required, others are optional with `?` |
| union | union of its alternatives |
| reference | the referenced named type |

64-bit integers are TypeScript `number`, as JSON parsing in JavaScript produces. Date and time formats are `string`. A
deprecated object property carries a `@deprecated` JSDoc tag.

A named schema becomes an exported declaration in `models.ts`, named after the final dot-separated part of its schema
name, made a valid identifier by replacing other characters with `_` and suffixed with `_` when it is a JavaScript or
TypeScript reserved word, including strict-mode and module reserved words such as `interface` and `await`. Objects
become `interface` declarations; other schemas become `type` aliases, and a named reference becomes an alias of the
type it refers to. Every use of the schema, including recursive references, refers to that name. Named schemas
sharing a TypeScript name must be identical, wherever they occur, including nested inside each other; otherwise
generation fails naming both schemas. A reference resolves only to a schema with exactly the referenced name, never to
a different schema that shares its TypeScript name; generation fails when a reference resolves to no reached schema.
When no named schema is reached, `models.ts` is still an ES module, with an empty `export {}`.

## Generated API files

For an API `Books` with endpoints `list`, `get`, and `create`, `books.ts` contains:

```typescript
export interface BooksListRequest {
  xRequestId: string;
  page?: number;
  authorId?: models.AuthorId[];
}

export type BooksListResponse = { kind: "Ok"; status: 200; body: models.Book[] };

export type BooksGetResponse =
  | { kind: "Ok"; status: 200; body: models.Book }
  | { kind: "NotFound"; status: 404 };

export interface BooksClient {
  /** List books */
  list(request: BooksListRequest, init?: RequestInit): Promise<BooksListResponse>;
  get(request: BooksGetRequest, init?: RequestInit): Promise<BooksGetResponse>;
  create(request: BooksCreateRequest, init?: RequestInit): Promise<BooksCreateResponse>;
}

export class FetchBooksClient implements BooksClient { ... }
```

API files import `models.ts` as the type-only namespace `models`. Every generated name is prefixed by the API's
simple name, so `index.ts` can re-export several APIs whose endpoints
share names. Method names, request field names, response variant names, and response header field names come from the
shared client generation model and therefore equal those of the Kotlin client targets. Response type names use the
Kotlin response name, such as `ListResponse`, after the API prefix.

### Requests

Each endpoint with inputs has a request interface. Path variables and required inputs are required fields. Optional
and defaulted queries and headers are optional fields; an omitted defaulted value sends the definition default,
encoded at generation time. Fixed headers are not fields and are always sent. A remaining path is a `string[]`, one
element per segment, and a repeated query is an array whose values keep their order. An encoded request body is the
`body` field, optional when the endpoint also accepts no body. With several body representations, an optional
`contentType` field selects one by media type and defaults to the first declared representation. An endpoint without
inputs takes no request argument, and one whose fields are all optional may omit it.

Every method also accepts a `RequestInit`, so callers can pass an `AbortSignal`, a credentials mode, or extra headers.
Its options apply except `method` and `body`, which the endpoint determines. Its headers are applied after the
endpoint's, so a header passed this way that the endpoint also declares replaces the endpoint's value.

### Responses

Each endpoint's response type is a union with one member per output, in declaration order. A member has a `kind` field
holding the variant name, a `status` field typed as the exact status, a union of a status set's statuses, or `number`
for a range, a `body` field when the output declares a body, which may be `undefined` when the output also allows no body, and a
`headers` object when the output declares non-fixed headers. Required and defaulted response headers are typed by
their schema, and optional ones may be `undefined`. Consumers narrow responses with `switch (response.kind)`.

### Client

The client class keeps its options in a private property whose name differs from every endpoint method, and an
endpoint named `constructor` is declared with a computed key, so every endpoint name remains callable.

`FetchBooksClient` takes `FetchClientOptions`:

- `baseUrl`, a string or `URL`, whose path and query are kept as in the Java HttpClient target: the endpoint path is
  appended below the base path, and endpoint queries follow a base query;
- an optional `fetch` implementation, defaulting to the global `fetch` called without a receiver;
- optional `headers`, a `HeadersInit` or a function returning one or a promise of one, sent with every request before
  endpoint headers, for authentication and similar concerns;
- an optional `init`, a `RequestInit` merged into every request before the per-call one.

## Wire encoding

Path, query, and header values are encoded from their schema: strings unchanged, numbers and booleans with `String`, and
enum values unchanged. A schema that is not a scalar or an enum cannot be encoded and fails generation. Literal path
segments are sent unchanged, while path, remaining-path, and query values and query names are percent-encoded once as
UTF-8 keeping only RFC 3986 unreserved characters, like the Java HttpClient target.

A body whose media type is `application/json` or has a `+json` suffix is encoded with `JSON.stringify` and decoded with
`JSON.parse`. A body with any other media type must have a scalar or enum schema: strings are sent unchanged, numbers
and booleans with `String`, and decoding parses the received text by the same schema. Received text for an `INTEGER`
schema must be a finite integer and for a `NUMBER` schema a finite number; these rules also apply to response
headers. Any other body fails generation.
The selected representation's media type is sent as `Content-Type`.

Decoded JSON is not validated against its schema at runtime: TypeScript types describe what a conforming server sends.

## Response decoding

Outputs are tried in declaration order and the first whose status matcher accepts the response status is decoded. For
that output the generated client:

- requires each fixed output header to have its encoded value;
- selects a body representation by matching the received `Content-Type` to declared representations in declaration
  order with the compatibility rule in [HTTP media types](media-types.md#compatibility). A response without
  `Content-Type` represents `noBody` only when its body is empty and that alternative is declared;
- decodes required, optional, and defaulted response headers by their schema, comparing names case-insensitively. A
  missing optional header is absent and a missing defaulted header uses the definition default.

A status that no output accepts, or a response whose headers or body do not conform to the selected output, rejects the
returned promise with `UnexpectedResponseError`, which carries the endpoint ID, the status, the headers, and the body
text. Errors thrown by `fetch` itself, such as network failures and aborts, propagate unchanged.

## Unsupported endpoint shapes

Besides the checks shared by every client target, generation fails with the API and endpoint ID when:

- the endpoint uses `CONNECT` or `TRACE`, which `fetch` refuses to send;
- a `GET` or `HEAD` endpoint declares an encoded request body, which `fetch` refuses to send;
- an output uses a custom status matcher, whose predicate cannot run in TypeScript;
- a request header declares `Content-Type` while the endpoint declares an encoded request body;
- a parameter, header, or body schema cannot be encoded as described above.

Generation also fails when two selected APIs share a simple name, or when a model name equals a generated API or runtime
declaration name, since `index.ts` re-exports all of them.

## Configuration

The target has no options of its own. The Gradle DSL adds a `typescriptFetch` built-in target method whose
`outputDirectory` is required and is usually a directory inside a frontend project, with the same execution-name rules
as the other built-in methods; see [Gradle](gradle.md). Maven uses the execution's ordinary `outputDirectory`. tapik
replaces the files it generated, removes files it generated earlier but no longer generates, and refuses to overwrite
an existing file it did not generate. The directory should be dedicated to generated code, and under Gradle it must be.

A frontend compiling the sources with `NodeNext` module resolution must be an ES module package, with `"type":
"module"` in its `package.json`; bundler resolution has no such requirement.

## Verification

The target has a generated-source snapshot specification. Runtime specifications run generated clients with Node.js,
which strips TypeScript types, against the JDK's built-in HTTP server, checking outgoing methods, URLs, headers, and
bodies, successful responses, declared errors, unexpected responses, base-URL handling, and caller headers and
`RequestInit`. When TypeScript is installed in the repository's `node_modules`, a specification also type-checks the
generated sources and a typed consumer with `tsc` under strict `bundler` and `NodeNext` settings, including the
sources of an API that reaches no named schema and uses only a remaining path. Tool processes run with a timeout and
are terminated when it elapses. Both run when their
tool is available and are skipped otherwise, except that the main CI build sets `TAPIK_REQUIRE_TYPESCRIPT=true`,
installs TypeScript first, and fails when either tool is missing. The host-parity fixture includes a
`typescript-fetch` execution.
