# HTTP media types

`MediaType` represents a concrete body media type, not an `Accept` range. It uses the token, quoted-string, and
parameter grammar of [RFC 9110 sections 5.6 and 8.3](https://www.rfc-editor.org/rfc/rfc9110.html#section-8.3.1),
without a Spring dependency. Construction rejects invalid syntax with `IllegalArgumentException` and a position
and reason, before a body or target can use it.

## Syntax and rendering

- Require non-empty ASCII HTTP tokens for type, subtype, and parameter names, and exactly one separating slash.
  Wildcards in type/subtype are rejected: media ranges belong to negotiation, not body definitions.
- Accept token or double-quoted parameter values, including valid quoted-pair escapes and empty quoted values.
  Quoted strings allow HTAB, visible ASCII, and Latin-1 octets from `0x80` through `0xFF`, including the C1 range.
  They reject CR, LF, DEL, and code points beyond Latin-1. Charset values must themselves decode to a non-empty token.
- Allow spaces and tabs around semicolon separators and around the complete input, but not around `/` or `=`.
  Empty semicolon groups are accepted as permitted by the HTTP grammar and omitted from normalized output.
- Reject duplicate parameter names case-insensitively, even when values agree, rather than choosing a winner.
- `value` and `toString()` return normalized wire syntax: lowercase type/subtype and parameter names, no separator
  whitespace, unquoted token values, and escaped quoted strings when quoting is required. Retain parameter order.

## Identity

Type/subtype and parameter names compare case-insensitively. Parameter order and equivalent quoting/escaping do
not affect equality or hashing. Charset values compare case-insensitively; other values are opaque and case-sensitive,
including multipart boundaries and profile identifiers. No charset aliases, implicit charset defaults, registry
lookups, or additional media-specific parameter semantics are inferred.

Thus `Text/Plain;Charset="UTF-8"` equals `text/plain;charset=utf-8`, but `multipart/mixed;boundary=A` does not equal
`multipart/mixed;boundary=a`. Different explicit parameters remain distinct representations.

## Common values

`MediaType.Companion` provides a neutral baseline catalog using canonical registered values:

- application: `AtomXml`, `Cbor`, `FormUrlEncoded`, `GraphQlResponse`, `Json`, `NdJson`, `OctetStream`, `Pdf`,
  `ProblemJson`, `ProblemXml`, `Protobuf`, `RssXml`, `XhtmlXml`, `Xml`, and `Yaml`;
- image: `Gif`, `Jpeg`, and `Png`;
- multipart: `MultipartFormData`, `MultipartMixed`, and `MultipartRelated`;
- text: `EventStream`, `Html`, `Markdown`, `PlainText`, and `TextXml`.

The catalog contains concrete body media types only, so it intentionally has no wildcard equivalent of `*/*`.
Catalog values use the same validated constructor and value semantics as custom values. A caller defines any
unlisted registered or vendor media type directly, for example `MediaType("application/vnd.example+json")` or
`MediaType("application/json;profile=Book")`; catalog membership never restricts bodies or generated targets.

## Targets

Body uniqueness uses `MediaType` equality. OpenAPI Content Object keys and generated Spring mappings use its
normalized, validated `value`. Malformed endpoint media types never reach document generation or Spring startup.
This validates neutral syntax, not whether a target has a codec or supports a particular charset or media type.

## Content negotiation

`tapik-common-server` owns request media-type matching and response negotiation so every server target applies the
same rules without a framework dependency. `tapik-core` stays limited to the DSL and its values. Targets pass raw header
values and declared `MediaType` values; they do not parse media ranges themselves. These functions do not change
`MediaType` construction or identity.

### Media ranges

A media range is parsed from one `Content-Type` value or one element of an `Accept` list. Header values come from
clients, so range parsing is more lenient than `MediaType` construction:

- Spaces and tabs are ignored around the complete range, around `;` separators, and around `=`. Empty `;` groups are
  ignored.
- Type and subtype are non-empty ASCII HTTP tokens separated by one `/`, compared case-insensitively. `*/*` and
  `type/*` are allowed, and a lone `*` means `*/*`. A wildcard type with any other subtype, such as `*/json`, is
  invalid.
- A subtype beginning with `*+`, such as `application/*+json`, is a suffix wildcard.
- A parameter value is a non-empty token or a double-quoted string, which may be empty and may contain quoted-pair
  escapes. A missing value or a repeated parameter name, compared case-insensitively, is invalid.
- The parameter `q`, compared case-insensitively, is a quality value. After decoding, it must parse as a JVM `double`
  from `0` through `1`; any other value makes the range invalid. A range without `q` has quality `1`.
- A `charset` parameter whose decoded value is not a charset supported by the running JVM makes the range invalid.
  Charset aliases are not resolved for comparison.

An `Accept` value is split on commas outside double-quoted strings, and empty elements are ignored. Every remaining
element must be a valid range; one invalid element makes the whole header invalid.

### Compatibility

Compatibility ignores parameters. Two media types or ranges are compatible when:

- either type is `*`;
- or both types are equal, and either both subtypes are equal, or either subtype is `*`, or one subtype is a suffix
  wildcard `*+suffix` and the other subtype equals `suffix` or ends with `+suffix`.

For example, `application/*+json` is compatible with `application/json` and `application/problem+json`.

A request `Content-Type` matches a declared body media type when it parses as a valid range and is compatible with it.
A missing or invalid `Content-Type` matches nothing.

### Response selection

Response selection chooses one of the declared representations, in declaration order, for a raw `Accept` value:

1. A missing or blank `Accept` selects the first representation. An empty list selects nothing.
2. An invalid `Accept` selects nothing.
3. A range accepts a representation when it is compatible and every non-`q` parameter of the range is present on the
   representation with a matching value. Parameter names compare case-insensitively. Charset values compare
   case-insensitively; other values are case-sensitive. Double-quoted values and their equivalent tokens compare
   equally after quoted-pair escapes are decoded; single quotes are ordinary token characters.
4. Among the ranges accepting a representation, the most specific one gives its effective quality. Specificity orders
   `*/*` below `type/*` and suffix wildcards, below a concrete subtype; then more non-`q` parameters win; then the
   earlier range in the header wins. If the effective quality is `0`, the representation is excluded.
5. A declared representation whose `charset` the JVM does not support is never selected.
6. The remaining representation with the highest effective quality is selected. Ties go to the more specific
   effective range, then to the representation declared first.

Parameter spelling does not change specificity, quality, or tie breaking, including a most-specific parameterized
`q=0` exclusion.

### Vary

A response whose body representation was selected this way depends on `Accept`, so shared caches must key it by that
header. Every server target adds `Accept` to `Vary` on a response carrying a body, using one shared rule: given every
`Vary` field value already on the response, `Accept` is added unless an element, compared case-insensitively after
splitting on commas and trimming spaces, is already `Accept` or `*`. Existing values are kept unchanged, and `Accept`
is appended as a separate field line. Bodyless responses and the target's own `406` and `415` error responses are
unchanged.

These rules are the behavior previously implemented with Spring's parser in `tapik-common-spring`, which no longer
contains negotiation functions. A `tapik-common-spring` test keeps that earlier Spring-based implementation as a
reference and compares it with the shared functions over a corpus of `Accept` and `Content-Type` values, so the move
cannot silently change WebMVC behavior.

Single quotes deliberately differ from Spring's parser: they are ordinary token characters. A single-quoted `q` or
`charset` value is therefore not unquoted, and a single-quoted value containing non-token characters is invalid. The
comparison test lists these cases explicitly.
