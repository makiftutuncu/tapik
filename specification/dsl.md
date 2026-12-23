# DSL specification

## API and endpoint identity

Endpoints are declared only inside an `Api` and only through property delegation. The API ID and property name form
the endpoint ID. `Books.list` and `Authors.list` are distinct meaningful IDs.

```kotlin
object Books : Api() {
    val list by get(root / "books")
}
```

`Api.apiId` exposes the resolved API identity. The name is deliberately API-specific: `Api` does not declare an `id`
member, so endpoints may use the natural name `id` for a path variable or another resource definition. `Api()` derives
`apiId` from the concrete type's simple name, while `Api(apiId = "...")` selects an explicit non-blank identity. There
is no deprecated `Api.id` alias because retaining it would preserve the member collision this name avoids.

Delegation registers endpoints in declaration order without package scanning. An implementation should use Kotlin's
`provideDelegate` convention so registration occurs during API initialization rather than on first property access.
`Api.endpoints` exposes an ordered snapshot `List<Endpoint<*, *, *, *, *, Ready>>` for discovery. Mutating a castable
returned list cannot change the API's registered endpoints. This snapshot is necessarily star-projected, while each
delegated endpoint property retains its complete inferred generic type.

APIs compose explicitly through the same property-delegation mechanism:

```kotlin
object Library : Api() {
    val authors by including(Authors)
    val health by get(root / "health")
    val books by including(Books)
}
```

`including` is available only inside an `Api`. The delegated property evaluates to the original included API value and
retains its concrete Kotlin type; it does not copy the API or its endpoints. Included endpoints therefore keep their
original identities, so `Library.authors.list` is the same endpoint value with ID `Authors.list` as `Authors.list`.
The included API remains independently usable and requires no migration.

`Api.endpoints` recursively flattens inclusions at their declaration positions. In the example, all author endpoints
precede `Library.health`, which precedes all book endpoints. Nested inclusions apply the same rule at every level, so
declaration order and endpoint identity survive arbitrary nesting. `Api.includedApis` exposes an ordered snapshot of
the API's direct inclusions and their delegated property names; it does not duplicate endpoint definitions.

An API cannot include itself directly or transitively. Each API ID and qualified endpoint ID must be unique within a
composed tree, so including the same API twice or combining distinct APIs with colliding IDs fails while the composed
API initializes. Inclusion properties used by compiled source targets must be public and retain the included API's
concrete type so generated code can follow the delegated property path without reflection.

## Endpoint structure

The conceptual endpoint type is:

```kotlin
Endpoint<
    P : Paths,
    Q : Queries,
    H : Headers,
    I : Input,
    O : Outputs,
    S : EndpointState
>
```

Endpoint identity has two compile-time states. Standard method builders produce an immutable `Endpoint<..., Draft>`.
Property delegation creates a new `Endpoint<..., Ready>` whose qualified ID combines the API ID and property name.
Only ready endpoints expose `id` and may be consumed by targets. Endpoint modifiers are available only on draft
endpoints and return new draft values, allowing ordinary Kotlin functions to compose definitions before declaration
without creating multiple ready endpoints with the same ID.

Every endpoint initially has `noHeaders`, `noInput`, and `DefaultOutput`. `NoInput` is the type of the `noInput`
value. `DefaultOutput` means one empty `200`
response and is replaced when the first explicit output is added.

`Method` is a simple enum containing `GET`, `HEAD`, `POST`, `PUT`, `PATCH`, `DELETE`, `CONNECT`, `OPTIONS`, `TRACE`,
and `QUERY`. The method is part of the endpoint value; it does not need its own generic type parameter.

All ordered heterogeneous collections use fixed-arity types from zero through eight. Concrete element types are
preserved exactly. Reaching a ninth element is a compilation failure.

The shared tuple algebra consists of `Tuple0` through `Tuple8`. `Tuple0` is the empty value; each non-empty tuple
stores its elements in `_1` through `_8` and exposes them in declaration order through `values`. `NonEmptyTuple`
distinguishes `Tuple1` through `Tuple8` wherever an empty collection is not valid. Every tuple has
structural value semantics.

Tuple values are publicly readable structural results of the DSL, not a second public construction API. Non-empty
tuple constructors, their generated `copy` functions, and generic tuple appending are internal to core. Public code
constructs domain tuples only through validated factories and endpoint modifiers such as `bodiesOf`, `headersOf`,
`input`, `header`, and `output`.

## URI

URI fragments are reusable and composed with `/` for path segments and `+` for query parameters.

```kotlin
val book = root / "books" / path.uuid("bookId")
val pagedBooks = root / "books" + query.int("page").optional(default = 1)
```

URI construction always starts with the `root` value. A string passed to `/` is an already-encoded path fragment and
may contain multiple segments. Leading and trailing `/` characters are normalized away at composition boundaries;
each remaining segment is appended to the URI's path list without encoding or decoding. A fragment with no segments,
or with an empty segment caused by repeated internal separators, is rejected. The empty path list represents `/`, and
trailing slashes do not distinguish otherwise equal URIs.

Static fragments do not consume typed tuple arity. Declaration order is preserved. Path variables are always
required. `Paths` and `Queries` alias tuples of path values and query definitions respectively; their concrete arity
aliases are `Paths0` through `Paths8` and `Queries0` through `Queries8`. Domain APIs use these aliases instead of
exposing the underlying tuple types.

Literal path fragments are stored as already-encoded URI text. A literal segment rejects an unencoded `?` or `#`,
because either would end the path and turn the rest into a query or fragment; write `%3F` or `%23` instead. Typed path and query values remain separate from those
fragments and are converted to wire text by their formats; percent-encoding of dynamic values belongs to the client or
server target that handles the URI.

`Uri.segments` is a list of `PathSegment` values. A literal fragment contributes one literal segment per `/`-separated
part; a `PathVariable<Value>` is both a path segment and the exact value stored in the URI's `Paths` tuple. Variable
names are non-blank URI-template names and unique within a URI. `Uri.toString()` joins literal segments and variable
names such as `{bookId}` into the complete path template.

`path.remaining("path")` defines a required wildcard consuming one or more final path segments as a `List<String>`.
It is represented by the distinct `RemainingPath` type, consumes one path-tuple position, and renders as `{*path}`.
Its format converts between the list and one slash-separated wire value while rejecting empty lists, empty segments,
and segments containing `/`. A remaining path must be the final path definition: Kotlin overload resolution prevents
appending another literal or path variable, while query parameters may still follow it.

Generic and convenient path-variable builders coexist:

```kotlin
path<BookId>(name = "bookId", format = bookIdFormat)
path.string("slug")
path.uuid("bookId")
path.remaining("path")
```

`path` is an alias of `PathVariable.Companion`, where all built-in builders live. The companion implements a shared
named-defaults interface that query parameters, headers, and similar named values can also implement without
duplicating the common factory shape. This keeps generic construction and discoverable built-ins on the domain type.

Queries preserve one of three presence modes in their types:

```kotlin
query.string("term")                    // required
query.string("term").optional()         // optional without a default
query.int("page").optional(default = 1) // optional with a default
query.uuid("authorId").repeated()        // required list
```

The scalar representation is `QueryParameter<Value, Presence>`, using the shared `Required`, `Optional`, and
`Default<Value>` presence types. Generic construction is available as `query<Value>(name, format)`, while `query`
aliases `QueryParameter.Companion` for the same built-in factory surface as `path`. Query names are non-blank,
contain no query delimiters or whitespace and are unique among endpoint definitions. A repeated query is one endpoint
definition backed by `RepeatedQueryParameter<Element, Presence>`. Its format transforms from `Format<Element,
Representation>` to `Format<List<Element>, List<Representation>>`, making its decoded endpoint value a list without
adding a generic parameter to `QueryParameter`. Repeated wire occurrences do not add definitions or consume tuple
arity. Calling `.repeated()` is available only on scalar required or optional parameters, so repetition cannot be
applied twice or after a scalar default has been assigned.

Appending with `+` preserves declaration order and the exact value and presence types in `Queries0` through
`Queries8`. `Uri.toString()` renders query templates after the path, such as `/books?term={term}&page={page}`.
Once the first query parameter is appended, path fragments and path variables can no longer be appended.

Convenience builders such as `path.uuid`, `query.int`, and `header.uuid` delegate to the same underlying typed
constructors.

## Formats

One generic format combines a codec and schema:

```kotlin
Format<Value, Representation>
```

Both types are non-null. A codec uses tapik's dependency-free `Outcome`, whose failure contains one or more
`OutcomeError` values. A decode error has a message and may retain a cause and a string location. Custom decoders return
failures for invalid input; exceptions thrown by custom decoders or encoders propagate to the caller. Schemas are
untyped; the enclosing `Format<Value, Representation>` establishes their relationship to the Kotlin type.

Every format can be lifted to repeated values. `Format<Value, Representation>.repeated()` returns
`Format<List<Value>, List<Representation>>`, decodes every representation while accumulating failures, encodes each
value independently, and wraps the original schema in an array schema.

String and byte-array formats may be public type aliases. Parameters use string formats; bodies use byte-array
formats. A body owns its media type separately so one format can serve default, vendor-specific, and problem media
types.

The cached string defaults live on `Format.Companion`; `format` is an ergonomic alias of that companion.
`FormatDefaults<Representation>` describes the common scalar-format shape for any representation, and
`StringFormats` implements it for `String`. Defaults are named after their Kotlin types: `boolean`, `byte`,
`short`, `int`, `long`, `float`, `double`, `bigInteger`, `bigDecimal`, `string`, `uuid`, `localDate`, `localTime`,
`localDateTime`, `offsetTime`, `offsetDateTime`, `instant`, `duration`, and `period`. Their scalar schemas use a
standard format hint where one exists. The first release of the multiplatform core makes `Boolean`, `Byte`, `Short`,
`Int`, `Long`, `Float`, `Double`, `String`, and enum defaults available from common Kotlin. The JVM variant also
keeps the existing Java number, UUID, and time defaults on formats, paths, queries, and headers.
A failed parse produces a structured decode failure and retains the
parsing exception as its cause.

Enum defaults use exact Kotlin constant names on the wire:

```kotlin
val stateFormat: StringFormat<BookState> = format.enumValue<BookState>()
val stateQuery: QueryParameter<BookState, Required> = query.enumValue<BookState>("state")
```

`enumValue<Value>()` is available on the string defaults surface and derives the complete ordered constant set from
the reified enum type. It encodes `Enum.name`, accepts only an exact name while decoding, reports the received value
and allowed names in a structured failure, and supplies an `EnumSchema` containing those same names. Concrete
path-variable, query-parameter, and header companions expose matching named factories, preserving the enum type and
presence in endpoint types. (`enum` itself is a Kotlin keyword, hence the `enumValue` name.)

Value-class formats favor discoverable transformation syntax:

```kotlin
val bookIdFormat =
    format.uuid
        .transform(decode = ::BookId, encode = BookId::value)
        .named("BookId")
```

`transform` is safe by default: exceptions from its decoding transformation become decode failures with the original
exception as their cause. `transformOrThrow` provides the explicit propagating variant. Both reuse the original wire
representation and schema. `named` immutably assigns the schema name.

`UnionSchema` describes a value that must match exactly one of at least two alternatives. Alternative order is
preserved. An optional `SchemaDiscriminator` names the wire property used to select an alternative and may define
explicit value-to-schema mappings plus a default mapping. Discriminator mappings target `ReferenceSchema` values so
component names remain neutral and are interpreted consistently by each target's naming policy.

Union alternatives and discriminator mappings are immutable snapshots. Blank discriminator property names or
discriminating values are rejected while building the schema, before a target runs.

Kotlin serialization body builders are enabled by:

```kotlin
import dev.akif.tapik.format.kotlinx.jsonBody

val defaultJson = jsonBody<Book>(format = Json.Default)
val configuredJson = jsonBody<Book>(format = applicationJson)
```

Every body is attached to its concrete format when built. Body builders take the serialization format directly and
do not consult API or tapik-global configuration. Derived core formats are cached by registry, serialization-format,
and serializer identity. Concurrent lookups reuse the same live format instance. Cache keys and values are weakly
held, so the cache does not retain an otherwise unreachable registry, serialization format, serializer, derived
format, or its defining classloader; a collected format may be recreated by a later lookup. `Json.Default` is the
default argument for the Kotlin serialization JSON builder.

Kotlin serialization schema derivation covers primitives, enums, lists, maps, nullable properties, objects, value
classes, sealed hierarchies, and finitely registered open polymorphic hierarchies. Recursive object and polymorphic
references are retained as schema references. Object schema properties retain separate `required` and `deprecated`
flags; derivers set each flag only when their source metadata can express it reliably.

Primitive Kotlin values and standard Java time values are resolved through the same shared built-in scalar catalog.
The catalog is independent of either serialization integration so their corresponding schema types and formats cannot
drift.

Kotlin serialization derivation uses serializer descriptors and does not fully mirror every `Json` setting that can
change the wire shape:

- `Json.namingStrategy` changes object property names, but derived ordinary object schemas retain descriptor names.
- `Json.explicitNulls = false` changes null-property encoding and decoding, but derived `required` flags still follow
  descriptor defaults.
- `Json.allowStructuredMapKeys = true` encodes maps with structured keys as flat arrays of key-value pairs, while the
  deriver still produces a `MapSchema`.

Callers who need schemas to describe these configured wire shapes must supply an explicit root schema. Polymorphic
derivation separately rejects a configured naming strategy because it cannot derive discriminator names faithfully.

`KotlinxSchemaRegistry` is an immutable set of schema registrations matched after removing a trailing `?` from each
serializer descriptor name. A caller may register either a fixed `Schema` or a
`KotlinxSchemaProvider` using a serializer or descriptor. Providers receive the resolved `SerialDescriptor`.
Registrations apply recursively to roots, object properties, nullable values, collection elements, and map keys or
values. Nullability wraps the registered schema. Built-in Java time descriptor names map to their string formats, but
Kotlin serialization callers must still supply actual
serializers for those Java types; tapik does not invent codecs.

JSON polymorphism is derived from both the serializer and the selected `Json` instance, and requires at least two
alternatives. Sealed alternatives retain their serializer declaration order. Kotlin serialization does not expose open
serializer-module registration order, so open alternatives are ordered by serialized type name to keep generated
schemas deterministic. Each alternative is a named object schema containing the required discriminator property with
its exact serialized type name, and the enclosing `UnionSchema` maps those values to the alternatives.
`@JsonClassDiscriminator` overrides the selected `Json` instance's global discriminator name just as it does for the
codec.

Format construction fails when a polymorphic descriptor has fewer than two finite alternatives, uses a default
polymorphic provider, has a non-object alternative, conflicts with the discriminator property, disables discriminators,
or uses array polymorphism. `ClassDiscriminatorMode.ALL_JSON_OBJECTS` also fails until ordinary object schemas can
represent that mode faithfully. Descriptor-only schema derivation uses `Json.Default`; callers needing configured
polymorphism must provide their `Json` instance.

`jsonFormat`, `jsonBody`, and `deriveSchema` accept a `KotlinxSchemaRegistry` through a `registry` parameter. They
default to `KotlinxSchemaRegistry.Default`. A caller-owned root `schema` bypasses derivation and the registry. Derived
formats are cached by `Json` identity, registry identity, and serializer identity. Different registries cannot reuse
one another's formats or schemas.

Jackson 3 body builders are provided independently by `dev.akif:tapik-format-jackson`:

```kotlin
import dev.akif.tapik.format.jackson.jsonBody

val defaultJson = jsonBody<Book>()
val configuredJson = jsonBody<Book>(format = applicationObjectMapper)
```

The default Jackson format uses an `ObjectMapper` with the Jackson Kotlin module registered. A supplied mapper controls
wire encoding, decoding, property visibility, JSON names, and property order. Jackson formats are cached by registry,
mapper, and Kotlin-type identity; custom mappers and registries remain isolated from one another. Cache entries do not
retain otherwise unreachable registries, mappers, types, formats, or their defining classloaders.

Jackson schema derivation has the same initial structural coverage as Kotlin serialization: primitives, enums, lists,
maps, nullable properties, objects, value classes, recursive references, constructor defaults, and deprecation flags.
Standard Java time values are built-in scalar types and derive their string wire shapes wherever they occur.
`LocalDate` uses the `date` format;
`Instant` and offset/zoned date-time values use `date-time`; local time and date-time values use `time-local` and
`date-time-local`; offset time uses `time`; and `Duration` and `Period` use `duration`. The derived object shape follows
Jackson's effective serialization properties, including configured names, ignored properties, and order. Polymorphic
and sealed types still fail format construction until Jackson-specific derivation is implemented against the neutral
union algebra and shared conformance cases.
`@JsonUnwrapped` fields are a known exception: Jackson flattens them on the wire, while derived schemas retain them as
nested properties. The enclosing value needs an explicit schema.

`JacksonSchemaRegistry` is an immutable set of schema registrations, separate from the `ObjectMapper`. A caller may
register either a fixed `Schema` or a `JacksonSchemaProvider` for a Kotlin or Java class. Providers receive Jackson's
resolved `JavaType`, allowing one registration to account for generic arguments. A registration applies at every
matching position during derivation, including object properties, nullable values, collection elements, and map keys
or values. Nullability remains structural and wraps the registered schema when the matching Kotlin type is nullable. A
matching registration is caller-owned and bypasses serializer-shape validation only for that value; unregistered
surrounding and nested values retain normal compatibility validation.

`jsonFormat`, `jsonBody`, and `deriveSchema` accept a `JacksonSchemaRegistry` through a `registry` parameter, defaulting
to `JacksonSchemaRegistry.Default`. Derived-format cache entries are isolated by mapper identity, registry identity,
and Kotlin type. Registries with different registrations cannot reuse one another's formats or schemas. Reusing the
same mapper, registry instance, and type reuses the same live format instance.

Jackson derivation must reject serialization overrides whose wire shape is not supported, at format construction,
with `SchemaDerivationException` identifying the type or property and suggesting an explicit schema. This includes
ordinary `@JsonValue` wrappers, class/property serializers and converters, and module-registered serializers (including
overrides of scalar and collection element types). Existing enum derivation may retain its exhaustive string-value
encoding check. Ordinary Kotlin value-class unboxing remains supported; custom value-class serialization does not.
Serialization annotations are read through Jackson introspection so mix-ins cannot bypass these checks.

`jsonFormat<Value>(format = mapper, schema = schema)` and `jsonBody<Value>(format = mapper, schema = schema)` attach
the caller's root schema without attempting derivation or consulting the registry. The non-reified format
builder accepts the same optional schema. An explicit schema describes the entire serialized value, including any
nested custom behavior; callers own its accuracy and the matching mapper's encoder/decoder behavior. Explicit-schema
formats do not enter the inferred-format cache, and cannot affect another call's schema. Supplying a schema must not
change wire encoding or decoding.

Gson body builders are provided independently by `dev.akif:tapik-format-gson`:

```kotlin
import dev.akif.tapik.format.gson.jsonBody

val defaultJson = jsonBody<Book>()
val configuredJson = jsonBody<Book>(format = applicationGson)
```

The default Gson format uses a `Gson` instance with tapik's Kotlin value-class adapter factory registered. A supplied
`Gson` controls wire encoding, decoding, field naming, and exclusion. Gson formats are cached by registry, `Gson`, and
Kotlin-type identity, with the same isolation and weak-retention rules as Jackson formats.

Gson binds JSON to fields reflectively and ignores Kotlin nullability and constructor defaults, and its built-in
adapters coerce JSON strings into numbers and Booleans. tapik keeps decoding type-safe instead of inheriting that
leniency: a derived Gson format parses the body as strict JSON, rejects trailing content, and validates the parsed tree
against the derived schema before binding. Every non-null Kotlin property is required and must not be `null`; only
nullable properties may be absent or `null`, and an absent nullable property decodes as `null` even when its constructor
declares a default. Scalars must have their schema's JSON kind, enums one of their encoded values, and arrays, maps, and
objects their schema's shape at every depth, including through recursive references. A violation is a
`Outcome.Failure`, like any other decoding failure. Encoding uses the supplied `Gson` unchanged, so whether a
`null` property is omitted or written follows its `serializeNulls` setting; derived schemas mark nullable properties as
optional either way.

Gson schema derivation covers primitives, `String`, enums, lists, sets, arrays, maps whose keys encode as JSON strings,
nullable values, objects, Kotlin value classes, and recursive references. An object schema follows Gson's effective
reflective view of the class: its non-excluded fields, including superclass fields, named by `@SerializedName` or the
configured field-naming strategy, in Gson's field order. Each field's Kotlin property supplies its type and nullability,
and `@Deprecated` properties are marked deprecated. Gson serializes enums by name or `@SerializedName`; derivation uses
each constant's actual encoded string and fails unless every constant encodes as a distinct string.

Kotlin value classes are a Gson hazard: the JVM inlines them in some positions and boxes them in others, so plain Gson
writes the same value either as its underlying value or as an object holding it. tapik's
`KotlinValueClassTypeAdapterFactory` makes boxed positions, such as collection elements and roots, encode and decode
as the underlying value too, so every position shares one wire shape. Inlined positions never call the value class's
constructor, so Gson does not run its `init` validation there. A supplied `Gson` must register the factory before
deriving a schema that contains a value class; derivation fails otherwise.

Derivation inspects the type adapter Gson selects for every value. It rejects, at format construction, with
`SchemaDerivationException` identifying the type or property and suggesting an explicit schema or a registry entry:
custom type adapters, serializers, and deserializers registered for a type, including overrides of scalar, enum, and
collection types; `@JsonAdapter`; `@SerializedName` alternate names, which Gson accepts when decoding but a schema
cannot describe; fields that Gson's exclusion rules exclude in only one direction, which would need different read and
write schemas; a `LongSerializationPolicy` that writes numbers as strings; complex map-key
serialization of non-scalar keys; sealed, abstract, and interface types; Java time types, which Gson cannot serialize
without a custom adapter; and Kotlin properties without a backing field that Gson would serialize. Built-in Java time
schemas are therefore available to Gson only through the registry or an explicit schema.

`GsonSchemaRegistry` is an immutable set of schema registrations with the same matching, nullability, provider, and
validation-bypass rules as `JacksonSchemaRegistry`. Providers receive Gson's resolved `TypeToken`. A registered value is
caller-owned: decoding validation accepts any JSON value where a registered schema applies, and the matching adapter
alone decides whether the value decodes. `jsonFormat`, `jsonBody`, and `deriveSchema` accept a registry through a
`registry` parameter, defaulting to `GsonSchemaRegistry.Default`.

`jsonFormat<Value>(format = gson, schema = schema)` and `jsonBody<Value>(format = gson, schema = schema)` attach the
caller's root schema without attempting derivation, consulting the registry, or validating decoded trees; the caller
owns its accuracy and Gson's leniency for that value. Explicit-schema formats do not enter the inferred-format cache.
Decoding still parses strict JSON and rejects a decoded `null` root value.

### Refined value types

Core defines `Outcome<T>` and `OutcomeError` in `dev.akif.tapik.outcome`. Domain validation and format decoders
use the same result and error types. The shared core depends only on the Kotlin standard library.

A refined value type is a Kotlin type that wraps exactly one raw value and only admits raw values satisfying a
predicate. `dev.akif:tapik-core` provides the building blocks, and the format integrations use them through
`dev.akif:tapik-common-format`.
tapik ships no concrete refined types; users define them for their own domains:

```kotlin
@JvmInline
value class PositiveInteger private constructor(override val get: Int) : ValueType<Int, PositiveInteger> {
    companion object : SmartConstructor<Int, PositiveInteger>(
        constructor = ::PositiveInteger,
        validation = { raw -> if (raw > 0) null else OutcomeError("Expected a positive integer, got $raw") }
    )
}
```

- `ValueType<Raw, Self>` exposes the raw value through `get`. `Self` is the implementing type itself.
- `SmartConstructor<Raw, Self>` is the refined type's companion object. Its `validation` function returns `null` for a
  valid raw value or the `OutcomeError` describing why it is invalid. The refined type owns that error entirely: its
  message, location, and cause. `of` returns a `Outcome<Self>` carrying that error unchanged, `orNull` returns a
  nullable value, and `orThrow` throws `RefinementException`, an `IllegalArgumentException` carrying the errors.
- The `tapik-core` Kotlin Multiplatform artifact provides `ValueType`, `SmartConstructor`, and
  `RefinementException` in `dev.akif.tapik.valuetypes`. The value types work from `commonMain` on JVM-compatible
  targets, JavaScript, iOS ARM64 devices and simulators, and macOS ARM64. The format integrations use the same
  declarations through `tapik-core-jvm`, which targets Java 25.
- A refined type may be a value class or an ordinary class. Its raw type is read from its `ValueType` supertype and must
  be a concrete type. Its smart constructor is its companion object.
- Every constructor of a refined type is private, so the smart constructor's `of`, `orNull`, and `orThrow` are the only
  ways to create a value and validation cannot be bypassed. Format integrations reject, at format creation, a refined
  type without a `SmartConstructor` companion or with a non-private constructor.

Refined types are transparent on the wire and in schemas: every format encodes the raw value exactly as it would encode
`Raw`, and derives exactly the raw type's schema, without naming it after the refined type. Decoding always reads a
`Raw` value and passes it to `SmartConstructor.of`; a refinement failure is a `Outcome.Failure` carrying the smart
constructor's `OutcomeError` values unchanged, at every position: root values, object properties, nullable values,
collection elements, and map values. Integrations throw `RefinementException` from inside their serialization
libraries, and derived formats return its errors even when the library wraps it in another exception. A schema registry registration for the refined type still takes precedence over transparent derivation.

`Format<Raw, Representation>.refined(constructor)` turns any format into one for the refined type with the same
representation and schema. It lets string formats carry refined path variables, query parameters, and headers.

Per-integration behavior:

- Kotlin serialization: a refined type declares `@Serializable(with = ...)` using a serializer object extending
  `ValueTypeSerializer(serialName, rawSerializer, constructor)`. On the JVM, `ValueTypeSerializer(rawSerializer,
  constructor)` derives the serial name reflectively from the refined type's qualified name; the explicit form uses no
  reflection, for code that must stay platform independent. Its descriptor wraps the raw serializer's descriptor under that name, and schema derivation unwraps it,
  including through nullable descriptors.
- Jackson: `TapikValueTypeModule` serializes any `ValueType` as its raw value and deserializes through its smart
  constructor, at boxed and inlined value-class positions alike. tapik's default `ObjectMapper` registers it; a supplied
  mapper must register it before deriving a schema that contains a refined type, and derivation fails otherwise.
- Gson: `withTapikTypes()` also registers `ValueTypeAdapterFactory`, which encodes any `ValueType` as its raw
  value and decodes through its smart constructor. Because Gson binds inlined value-class fields directly, a derived
  Gson format also runs the smart constructor while validating the decoded tree, so inlined positions are refined too.
  A supplied `Gson` must register the factory before deriving a schema that contains a refined type. An explicit root
  schema skips tree validation, so inlined refined value-class fields are then not refined.

Jackson and Gson reject refined value types as map keys during derivation, because their key serializers would not
write the raw value.

## Request headers and input

Request headers belong directly to an endpoint and append in declaration order:

```kotlin
.header(authorization)
.headers(headersOf(requestId, traceId))
```

`.headers(...)` is a one-time bulk initializer available only while a draft endpoint has `Headers0` and accepts a
non-empty `Headers1` through `Headers8` value. After any headers have been initialized, `.header(...)` is the only
header modifier and appends one definition at a time. Both modifiers retain exact header types; reaching a ninth
header is a compilation failure. Ready endpoints expose neither modifier.

Headers retain required, optional, defaulted, or fixed presence. Query builders expose required, optional, and defaulted
presence, but no fixed modifier. Because queries use the shared `Presence` type, callers can construct a fixed query
directly; OpenAPI renders it as required with a constant value, while Spring RestClient and WebMVC generation reject
it. Header names compare case-insensitively for uniqueness.

The scalar representation is `Header<Value, Presence>`. Generic and convenient builders coexist on
`Header.Companion`:

```kotlin
header<BookId>(name = "X-Book-Id", format = bookIdFormat)
header.uuid("X-Request-Id")
header.string("X-Source").fixed("tapik")
Header.Authorization.optional()
Header.ContentLength
```

`Header.Companion` also provides a neutral catalog of common request and response fields. The catalog contains
`Accept`, `AcceptEncoding`, `AcceptLanguage`, `Authorization`, `CacheControl`, `Connection`, `ContentDisposition`,
`ContentEncoding`, `ContentLanguage`, `ContentLength`, `ContentLocation`, `ContentRange`, `ContentType`, `Cookie`,
`Date`, `ETag`, `Expires`, `Host`, `IfMatch`, `IfModifiedSince`, `IfNoneMatch`, `IfRange`, `IfUnmodifiedSince`,
`LastModified`, `Location`, `Origin`, `Pragma`, `Range`, `Referer`, `RetryAfter`, `Server`, `SetCookie`,
`TransferEncoding`, `Upgrade`, `UserAgent`, `Vary`, and `WWWAuthenticate`. Each value is a required header by default
and may use the ordinary presence and documentation modifiers. `ContentLength` uses the built-in `Long` format;
the remaining fields use the built-in `String` format because tapik does not yet model their structured HTTP field
grammars. Catalog values are conveniences, not restrictions: custom names and formats remain available through the
generic and named builders.

`headersOf` accepts between one and eight headers, preserves their exact types and declaration order in `Headers1`
through `Headers8`, and rejects duplicate names case-insensitively. `Headers0` represents the absence of headers and
`noHeaders` is its named DSL value; calling `headersOf()` with no arguments is intentionally unavailable.

Request input has distinct states:

```kotlin
NoInput
BodyInput<B : Bodies>
```

Only an endpoint with `NoInput` offers `.input(...)`, so a second input is a compilation failure. Bodies within one
input are alternative media representations of exactly one logical Kotlin type:

```kotlin
.input(jsonBody<CreateBook>())
.input(bodiesOf(jsonBody<UpdateBook>(), noBody))
```

`NoBody` is the type and `noBody` is its DSL value. It may appear at most once and counts toward the arity limit. To
keep that rule simple and type-safe, `noBody` must be the final argument to `bodiesOf`. Multiple real
bodies must use the same declared Kotlin type and distinct media types.

`Bodies` is non-empty by construction. `bodiesOf` and the single-body overloads are the public construction boundary;
request and output bulk modifiers validate received body groups before accepting them.

`MediaType` validates and normalizes a concrete HTTP media-type string at construction (see `media-types.md`).
Equality follows type/subtype and parameter identity, so equivalent spellings cannot bypass body uniqueness.
Built-in values cover common application, image, multipart, and text representations while the public constructor
remains available for registered and vendor-specific values. A `Body<Value>` combines one media type with a
`ByteArrayFormat<Value>`; format integrations such as Kotlin serialization provide convenient builders including
`jsonBody<Value>()`.

## Outputs

`Status` is a validated data class, not an enum. Named constants cover standard statuses without excluding extension
codes. The constructor accepts every integer from `100` through `599` and rejects values outside that HTTP status
domain. Value equality depends only on that integer. Keeping it as a regular class also lets status-set builders expose
Kotlin's natural vararg syntax. A status becomes an exact matcher when combined with a body. Other matcher values use
the same output grammar:

```kotlin
statusesOf(Status.Ok, Status.Created) with noBody
statusesIn(400..499) with noBody
statusMatching("successful extension status") { status -> status.code in 290..299 } with noBody
```

The stable named catalog follows the IANA HTTP Status Code Registry and is grouped by class:

- informational: `Continue` (100), `SwitchingProtocols` (101), `Processing` (102), `EarlyHints` (103);
- success: `Ok` (200), `Created` (201), `Accepted` (202), `NonAuthoritativeInformation` (203), `NoContent`
  (204), `ResetContent` (205), `PartialContent` (206), `MultiStatus` (207), `AlreadyReported` (208), and
  `ImUsed` (226);
- redirection: `MultipleChoices` (300), `MovedPermanently` (301), `Found` (302), `SeeOther` (303),
  `NotModified` (304), `UseProxy` (305), `Unused` (306), `TemporaryRedirect` (307), and `PermanentRedirect` (308);
- client error: `BadRequest` (400), `Unauthorized` (401), `PaymentRequired` (402), `Forbidden` (403), `NotFound`
  (404), `MethodNotAllowed` (405), `NotAcceptable` (406), `ProxyAuthenticationRequired` (407), `RequestTimeout`
  (408), `Conflict` (409), `Gone` (410), `LengthRequired` (411), `PreconditionFailed` (412), `ContentTooLarge`
  (413), `UriTooLong` (414), `UnsupportedMediaType` (415), `RangeNotSatisfiable` (416), `ExpectationFailed`
  (417), `ImATeapot` (418), `MisdirectedRequest` (421), `UnprocessableContent` (422), `Locked` (423),
  `FailedDependency` (424), `TooEarly` (425), `UpgradeRequired` (426), `PreconditionRequired` (428),
  `TooManyRequests` (429), `RequestHeaderFieldsTooLarge` (431), and `UnavailableForLegalReasons` (451);
- server error: `InternalServerError` (500), `NotImplemented` (501), `BadGateway` (502), `ServiceUnavailable`
  (503), `GatewayTimeout` (504), `HttpVersionNotSupported` (505), `VariantAlsoNegotiates` (506),
  `InsufficientStorage` (507), `LoopDetected` (508), `NotExtended` (510), and
  `NetworkAuthenticationRequired` (511).

The catalog retains conventional names for registered unused or obsolete codes so existing wire values remain
describable. A temporarily registered draft code does not become a stable named API; it remains available through the
validated constructor while its registration is temporary.

`statusesOf` takes one required status followed by zero or more statuses and produces a `StatusSet`, normalizing
duplicates. `statusesIn` requires a non-empty range contained by the valid HTTP status domain and produces a
`StatusRange`. `statusMatching` requires a non-blank description and produces a `CustomStatus` retaining its runtime
predicate. The description is the stable representation available to diagnostics and targets because predicate code
itself is not portable.

The output grammar is status matcher, body or bodies, then optional headers:

```kotlin
.output(Status.Ok with jsonBody<Book>())

.output(
    Status.Ok with bodiesOf(
        jsonBody<Book>(),
        anotherBodyRepresentation<Book>()
    )
)

.output(
    Status.Created with jsonBody<Book>() with headersOf(location)
)
```

`NoBody` may follow one or more body alternatives. The Spring targets expose that output's logical body as a nullable
`body` field defaulting to `null`; an output containing only `NoBody` has no body field.

Output headers preserve declaration order. Multiple `.output(...)` calls append distinct response alternatives.
Matcher kind, concrete headers, and concrete body formats remain in the output's generic type.

`Output` values are created through the status/body `with` grammar; their constructor and generated `copy` function
are internal to core. Attaching output headers accepts only non-empty `Headers1` through `Headers8` values and validates
their names before creating the next output value.

`Outputs` is a non-empty tuple of output alternatives, with `Outputs1` through `Outputs8` retaining every concrete
output type.
`DefaultOutput` is the distinct initial type and exposes its empty `200` response as a singleton at runtime. Adding
the first explicit output replaces that default with `Outputs1`; later calls append in declaration order. A ninth
output is a compilation failure, and duplicate exact statuses are rejected. Bodyless explicit responses use
`Status.NoContent with noBody`; no status-only special case exists.

Before an output is appended, tapik evaluates it against existing alternatives over every valid HTTP status code. Any
shared match is rejected with the conflicting status. A custom predicate that throws during this validation
produces a contextual construction failure retaining the original cause. Custom predicates are required to be pure and
deterministic. Targets provide tailored diagnostics for matcher kinds they cannot represent.

## Documentation and tags

Documentation follows the concepts and fields supported by OpenAPI. API and endpoint constructor arguments coexist
with individual immutable modifiers. Repeated documentation modifiers use last-value-wins semantics.

```kotlin
val create by post(
    uri = root / "books",
    summary = "Create a book"
)
    .description("Adds a book to the library.")
    .document(summary = "Create a book", description = "Adds a book.")
```

`EndpointDocumentation` owns the optional summary and description without adding generic parameters to `Endpoint`.
Blank present values are invalid. Omitting one value from `.document(...)` retains its current value. Documentation
modifiers are available only on draft endpoints.

Parameter definitions carry `ParameterDocumentation`, containing OpenAPI-aligned `description` and `deprecated`
values. This applies uniformly to path variables, query parameters, and headers; the same header documentation is used
when a header appears on a response. Immutable `.description(...)` and `.deprecated(...)` modifiers retain the
definition's concrete generic type, and presence or repetition modifiers preserve its documentation.

The generic smart constructors expose the same documentation at creation time:

```kotlin
path("bookId", bookIdFormat, description = "Book identifier", deprecated = true)
query("authorId", authorIdFormat, description = "Author filter", deprecated = true)
header("X-Request-Id", requestIdFormat, description = "Request trace", deprecated = true)
```

`description` defaults to absent and `deprecated` defaults to `false`, so existing `path(name, format)`,
`query(name, format)`, and `header(name, format)` calls retain their concise spelling and behavior. Smart constructors
preserve the format's decoded value type and create required definitions; subsequent presence and repetition modifiers
continue to preserve the supplied documentation.

A `BodyInput` carries `RequestBodyDocumentation` because OpenAPI documents the request body as a whole rather than an
individual media representation. Both `.input(body, description = ...)` and `.input(bodies, description = ...)`
initialize it, while `.requestBodyDescription(...)` replaces it without changing the input's generic type. An `Output`
carries `ResponseDocumentation`; `(Status.Created with noBody).description(...)` sets the OpenAPI response description.
When absent, targets may use their standard status description. Blank parameter, request-body, and response
descriptions are invalid. None of these documentation values participate in `Endpoint` generic parameters.

Endpoint builders accept an initial tag set. `.tag(value)` appends; `.tags(set)` replaces. Tags intentionally use set
semantics rather than declaration-order semantics, reject blank values, and are mutable only while the endpoint is a
draft.

## Design fixture

The `test-fixtures` module's `dev.akif.tapik.test.fixtures.library` package defines separate `Books`, `Authors`, and
`Rentals` APIs so operation IDs remain domain-qualified. Its representative endpoints are:

```text
GET  /books
GET  /books/{bookId}
POST /books
GET  /authors
GET  /authors/{authorId}
POST /authors
GET  /rentals
GET  /rentals/{rentalId}
POST /rentals
POST /rentals/{rentalId}/return
```

It includes transformed domain identifier formats, defaulted and repeated queries, an optional `LocalDate` query, a
required request ID header, Kotlin-serialization JSON inputs and outputs, multiple status alternatives, and response
`Location` headers. OpenAPI, RestClient, and WebMVC target tests generate all three APIs while retaining focused golden
coverage for the Books API.
