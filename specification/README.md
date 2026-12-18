# tapik specification

These documents describe tapik's intended behavior and design. Update the relevant specification before changing
public behavior, then use tests to check the implementation against it.

- [Product](product.md): purpose, users, promises, targets, and non-goals
- [DSL](dsl.md): agreed authoring experience and type-level model
- [HTTP media types](media-types.md): media type syntax, identity, common values, and target behavior
- [OpenAPI](openapi.md): OpenAPI interpretation, naming, and rendering behavior
- [Spring integrations](spring.md): RestClient, WebClient, and WebMVC generation and runtime behavior
- [Ktor integration](ktor.md): Ktor server route and client generation and runtime behavior
- [Java HttpClient integration](java-httpclient.md): framework-free client generation with the JDK `HttpClient`
- [TypeScript fetch integration](typescript-fetch.md): TypeScript models and `fetch` clients for frontend projects
- [Generation](generation.md): host-neutral target execution and API registries
- [Gradle](gradle.md): Gradle host identity, project scope, and execution DSL
- [Validation](validation.md): compile-time, format-construction, endpoint-construction, and target-compatibility
  failures
- [Structural snapshots](snapshots.md): collection and byte-array ownership guarantees
- [Development](development.md): build requirements and the specification/test-driven workflow
- [Documentation](documentation.md): website structure, narrative guides, API reference, and publishing model
