package dev.akif.tapik.target.typescript.fetch

import dev.akif.tapik.*
import dev.akif.tapik.valuetypes.DecodeResult

/** Wire mode used by edge-case headers. */
enum class EdgeMode { FAST, SLOW }

/** Endpoint shapes beyond the library fixture, generated and run by the TypeScript fetch specifications. */
object TsEdges : Api() {
    private val mode = header("X-Mode", format.enumValue<EdgeMode>())
    private val version = header.int("X-Version").fixed(2)

    /** Searches below a remaining path with defaulted, repeated, and enum inputs. */
    val search by
        get(
            uri =
                root / "search" / path.remaining("path") +
                    query.boolean("exact").optional(default = false) +
                    query.string("tag").repeated().optional(default = listOf("a", "b")),
            summary = "Search files"
        ).header(mode.optional(default = EdgeMode.FAST))
            .header(version)
            .output(
                Status.Ok with
                    body(MediaType.PlainText, text(SchemaType.STRING)) with
                    headersOf(
                        header.int("X-Count"),
                        header.string("X-Trace").optional(),
                        mode.optional(default = EdgeMode.SLOW)
                    )
            ).output(statusesOf(Status.BadRequest, Status.Conflict) with body(MediaType.ProblemJson, shape(problem)))
            .output(statusesIn(500..599) with noBody)

    /** Uploads one of several representations, or nothing, and returns one of several representations. */
    val upload by
        put(root / "items" / path.int("id"))
            .input(
                bodiesOf(
                    body(MediaType.Json, shape(item)),
                    body(MediaType("application/vnd.edge+json"), shape(item)),
                    noBody
                )
            ).output(
                Status.Ok with
                    bodiesOf(
                        body(MediaType.Json, shape(item)),
                        body(MediaType.PlainText, text(SchemaType.INTEGER)),
                        noBody
                    )
            ).output(Status.Accepted with noBody with headersOf(header.boolean("X-Async").fixed(true)))

    /** Takes no inputs at all. */
    val ping by
        get(root / "ping").output(Status.NoContent with noBody)

    /** Takes only optional inputs. */
    val flags by
        delete(root / "flags" + query.string("only").optional())
            .header(header.boolean("X-Dry-Run").optional())
            .output(Status.Ok with body(MediaType.PlainText, text(SchemaType.BOOLEAN)))
}

private val modeSchema: Schema = EnumSchema(listOf("FAST", "SLOW"), name = "dev.akif.edges.EdgeMode")

private val tagged: Schema =
    UnionSchema(
        alternatives =
            listOf(
                ObjectSchema(
                    mapOf(
                        "type" to SchemaProperty(EnumSchema(listOf("circle")), required = true),
                        "radius" to SchemaProperty(ScalarSchema(SchemaType.NUMBER), required = true)
                    ),
                    name = "dev.akif.edges.Circle"
                ),
                ObjectSchema(
                    mapOf(
                        "type" to SchemaProperty(EnumSchema(listOf("square")), required = true),
                        "side" to SchemaProperty(ScalarSchema(SchemaType.NUMBER), required = true)
                    ),
                    name = "dev.akif.edges.Square"
                )
            ),
        discriminator =
            SchemaDiscriminator(
                "type",
                mapOf(
                    "circle" to ReferenceSchema("dev.akif.edges.Circle"),
                    "square" to ReferenceSchema("dev.akif.edges.Square")
                )
            )
    ).named("dev.akif.edges.Figure")

private val item: Schema =
    ObjectSchema(
        mapOf(
            "name" to SchemaProperty(ScalarSchema(SchemaType.STRING), required = true),
            "mode" to SchemaProperty(modeSchema, required = true),
            "note" to SchemaProperty(NullableSchema(ScalarSchema(SchemaType.STRING)), required = false),
            "labels" to
                SchemaProperty(MapSchema(ScalarSchema(SchemaType.STRING), ScalarSchema(SchemaType.INTEGER)), true),
            "limits" to SchemaProperty(MapSchema(modeSchema, ScalarSchema(SchemaType.INTEGER)), required = false),
            "figures" to SchemaProperty(ArraySchema(tagged), required = true),
            "children" to SchemaProperty(ArraySchema(ReferenceSchema("dev.akif.edges.Item")), required = false),
            "legacy-id" to SchemaProperty(ScalarSchema(SchemaType.STRING), required = false, deprecated = true)
        ),
        name = "dev.akif.edges.Item"
    )

private val problem: Schema =
    ObjectSchema(
        mapOf(
            "title" to SchemaProperty(ScalarSchema(SchemaType.STRING), required = true),
            "status" to SchemaProperty(ScalarSchema(SchemaType.INTEGER), required = true)
        ),
        name = "dev.akif.edges.Problem"
    )

/** A body format that keeps text unchanged and only advertises [type] as its schema. */
private fun text(type: SchemaType): ByteArrayFormat<String> = shape(ScalarSchema(type))

/** A body format that keeps bytes as text and only advertises [schema]; the TypeScript target reads only schemas. */
internal fun shape(schema: Schema): ByteArrayFormat<String> =
    Format(
        codec =
            Codec(
                decoder = Decoder { value -> DecodeResult.Success(value.decodeToString()) },
                encoder = Encoder(String::encodeToByteArray)
            ),
        schema = schema
    )

/**
 * Endpoint names that collide with client class members, a remaining path as the only dynamic path, an integer text
 * body, and no named schemas.
 */
object TsNames : Api() {
    /** Reads below a remaining path; its name equals the client's options property. */
    val options by
        get(root / "files" / path.remaining("path"))
            .output(Status.Ok with body(MediaType.PlainText, shape(ScalarSchema(SchemaType.INTEGER))))

    /** Builds something; its name is a class constructor's. */
    val constructor by post(root / "build").output(Status.NoContent with noBody)
}

/** Schema names that are reserved words, and a named reference aliasing another named schema. */
object TsModelNames : Api() {
    private val reserved: Schema =
        ObjectSchema(
            mapOf("a" to SchemaProperty(ScalarSchema(SchemaType.STRING), required = true)),
            name = "example.interface"
        )

    val read by
        get(root / "read").output(
            Status.Ok with
                body(
                    MediaType.Json,
                    shape(
                        ObjectSchema(
                            mapOf(
                                "item" to SchemaProperty(reserved, required = true),
                                "alias" to
                                    SchemaProperty(
                                        ReferenceSchema("example.interface", name = "example.Alias"),
                                        required = true
                                    ),
                                "mode" to
                                    SchemaProperty(EnumSchema(listOf("on"), name = "example.let"), required = false)
                            ),
                            name = "example.Holder"
                        )
                    )
                )
        )
}
