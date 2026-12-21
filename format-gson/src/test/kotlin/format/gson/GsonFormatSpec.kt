package dev.akif.tapik.format.gson

import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import com.google.gson.LongSerializationPolicy
import com.google.gson.TypeAdapter
import com.google.gson.annotations.Expose
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import dev.akif.tapik.*
import dev.akif.tapik.common.format.SchemaDerivationException
import dev.akif.tapik.valuetypes.DecodeResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import java.time.LocalDate

class GsonFormatSpec :
    FunSpec({
        test("round-trip objects, nullable values, collections, maps, enums, and value classes") {
            val format = jsonFormat<Shelf>()
            val shelf =
                Shelf(
                    id = ShelfId("s1"),
                    label = null,
                    genre = Genre.SCIENCE_FICTION,
                    tags = listOf(Tag("a"), Tag("b")),
                    counts = mapOf("dune" to 2),
                    books = listOf(GsonBook("Dune", 412))
                )

            val encoded = format.encode(shelf).decodeToString()

            encoded shouldBe
                """{"id":"s1","genre":"sci-fi","tags":["a","b"],"counts":{"dune":2},"books":[{"title":"Dune","pages":412}]}"""
            format.decode(encoded.encodeToByteArray()) shouldBe DecodeResult.Success(shelf)
        }

        test("derive schemas from Gson's effective field names, Kotlin nullability, and deprecation") {
            jsonFormat<Shelf>().schema shouldBe
                ObjectSchema(
                    properties =
                        linkedMapOf(
                            "id" to
                                SchemaProperty(
                                    ScalarSchema(SchemaType.STRING, name = ShelfId::class.qualifiedName),
                                    true
                                ),
                            "label" to SchemaProperty(NullableSchema(ScalarSchema(SchemaType.STRING)), false),
                            "genre" to
                                SchemaProperty(
                                    EnumSchema(listOf("sci-fi", "FANTASY"), Genre::class.qualifiedName),
                                    true
                                ),
                            "tags" to
                                SchemaProperty(
                                    ArraySchema(ScalarSchema(SchemaType.STRING, name = Tag::class.qualifiedName)),
                                    true
                                ),
                            "counts" to
                                SchemaProperty(
                                    MapSchema(
                                        ScalarSchema(SchemaType.STRING),
                                        ScalarSchema(SchemaType.INTEGER, "int32")
                                    ),
                                    true
                                ),
                            "books" to SchemaProperty(ArraySchema(BOOK_SCHEMA), true, deprecated = true)
                        ),
                    name = Shelf::class.qualifiedName
                )
            val snakeCase = GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
            jsonFormat<Renamed>(format = snakeCase.withTapikTypes().create()).schema shouldBe
                ObjectSchema(
                    linkedMapOf(
                        "page_count" to SchemaProperty(ScalarSchema(SchemaType.INTEGER, "int32"), true),
                        "explicit" to SchemaProperty(ScalarSchema(SchemaType.STRING), true)
                    ),
                    Renamed::class.qualifiedName
                )
        }

        test("derive recursive references") {
            jsonFormat<Node>().schema shouldBe
                ObjectSchema(
                    linkedMapOf(
                        "value" to SchemaProperty(ScalarSchema(SchemaType.STRING), true),
                        "children" to SchemaProperty(ArraySchema(ReferenceSchema(Node::class.qualifiedName!!)), true)
                    ),
                    Node::class.qualifiedName
                )
            val format = jsonFormat<Node>()
            format.decode("""{"value":"a","children":[{"value":"b","children":[]}]}""".encodeToByteArray()) shouldBe
                DecodeResult.Success(Node("a", listOf(Node("b", emptyList()))))
            format
                .decode("""{"value":"a","children":[{"value":"b"}]}""".encodeToByteArray())
                .failureMessage() shouldContain "$.children[0].children is required"
        }

        test("decode absent and null nullable properties as null") {
            jsonFormat<Shelf>()
                .decode(
                    """{"id":"s","label":null,"genre":"FANTASY","tags":[],"counts":{},"books":[]}""".encodeToByteArray()
                ).shouldBeInstanceOf<DecodeResult.Success<Shelf>>()
            jsonFormat<Defaults>().decode("""{"required":"r"}""".encodeToByteArray()) shouldBe
                DecodeResult.Success(Defaults(required = "r", optional = null))
        }

        test("reject JSON that Gson would bind leniently or into nulls") {
            val format = jsonFormat<GsonBook>()
            mapOf(
                """{"title":"Dune"}""" to "$.pages is required",
                """{"title":null,"pages":1}""" to "$.title must not be null",
                """{"title":"Dune","pages":"412"}""" to "$.pages must be a number",
                """{"title":1,"pages":412}""" to "$.title must be a string",
                """{title:"Dune","pages":412}""" to "Use JsonReader.setStrictness",
                """{"title":"Dune","pages":412} {}""" to "trailing content",
                """[]""" to "$ must be an object",
                """null""" to "$ must not be null"
            ).forEach { (json, message) ->
                format.decode(json.encodeToByteArray()).failureMessage() shouldContain message
            }
            jsonFormat<Shelf>()
                .decode("""{"id":"s","genre":"horror","tags":[],"counts":{},"books":[]}""".encodeToByteArray())
                .failureMessage() shouldContain "$.genre must be one of [sci-fi, FANTASY]"
            jsonFormat<List<GsonBook>>()
                .decode("""[{"title":"Dune","pages":1},{"title":"Emma"}]""".encodeToByteArray())
                .failureMessage() shouldContain "$[1].pages is required"
        }

        test("reject Gson shapes that derived schemas cannot describe") {
            mapOf(
                {
                    jsonFormat<GsonBook>(
                        format = GsonBuilder().registerTypeAdapter(GsonBook::class.java, BookAdapter).create()
                    )
                } to "custom type adapter",
                {
                    jsonFormat<GsonBook>(
                        format = GsonBuilder().registerTypeAdapter(String::class.java, StringAdapter).create()
                    )
                } to "custom type adapter",
                {
                    jsonFormat<Counter>(
                        format = GsonBuilder().setLongSerializationPolicy(LongSerializationPolicy.STRING).create()
                    )
                } to "custom type adapter",
                { jsonFormat<Annotated>() } to "@JsonAdapter",
                { jsonFormat<AlternateNamed>() } to "@SerializedName alternate names",
                {
                    jsonFormat<OneWay>(format = GsonBuilder().excludeFieldsWithoutExposeAnnotation().create())
                } to "asymmetric field exclusion",
                { jsonFormat<Dated>() } to "java.time.LocalDate",
                { jsonFormat<Shape>() } to "sealed",
                { jsonFormat<Named>() } to "interface",
                { jsonFormat<Map<Tag, String>>() } to "map keys",
                { jsonFormat<Map<GsonBook, String>>() } to "map keys",
                { jsonFormat<Shelf>(format = GsonBuilder().create()) } to "KotlinValueClassTypeAdapterFactory"
            ).forEach { (create, message) ->
                shouldThrow<SchemaDerivationException> { create() }.message shouldContain message
            }
        }

        test("use registered schemas and their adapters for otherwise unsupported values") {
            val gson =
                GsonBuilder()
                    .registerTypeAdapter(LocalDate::class.java, LocalDateAdapter)
                    .withTapikTypes()
                    .create()
            val registry = GsonSchemaRegistry().withSchema<LocalDate>(ScalarSchema(SchemaType.STRING, "date"))
            val format = jsonFormat<Dated>(format = gson, registry = registry)

            format.schema shouldBe
                ObjectSchema(
                    linkedMapOf("on" to SchemaProperty(ScalarSchema(SchemaType.STRING, "date"), true)),
                    Dated::class.qualifiedName
                )
            format.decode("""{"on":"2026-12-18"}""".encodeToByteArray()) shouldBe
                DecodeResult.Success(Dated(LocalDate.of(2026, 12, 18)))
            format.decode("""{}""".encodeToByteArray()).failureMessage() shouldContain "$.on is required"
        }

        test("attach an explicit root schema without derivation, still rejecting malformed JSON and null roots") {
            val schema = ScalarSchema(SchemaType.STRING, "custom")
            val format =
                jsonFormat<Dated>(
                    format = GsonBuilder().registerTypeAdapter(LocalDate::class.java, LocalDateAdapter).create(),
                    schema = schema
                )

            format.schema shouldBeSameInstanceAs schema
            format.decode("""{"on":"2026-12-18"}""".encodeToByteArray()) shouldBe
                DecodeResult.Success(Dated(LocalDate.of(2026, 12, 18)))
            format.decode("null".encodeToByteArray()).failureMessage() shouldContain "decoded null"
            format.decode("{".encodeToByteArray()).shouldBeInstanceOf<DecodeResult.Failure>()
        }

        test("cache derived formats by Gson, registry, and type") {
            jsonFormat<GsonBook>() shouldBeSameInstanceAs jsonFormat<GsonBook>()
            val other = GsonBuilder().withTapikTypes().create()
            jsonFormat<GsonBook>(format = other) shouldNotBeSameInstanceAs jsonFormat<GsonBook>()
            jsonFormat<GsonBook>(registry = GsonSchemaRegistry()) shouldNotBeSameInstanceAs jsonFormat<GsonBook>()
        }

        test("build JSON bodies") {
            jsonBody<GsonBook>().run {
                mediaType shouldBe MediaType.Json
                format shouldBeSameInstanceAs jsonFormat<GsonBook>()
            }
            jsonBody<GsonBook>(mediaType = MediaType("application/vnd.book+json")).mediaType shouldBe
                MediaType("application/vnd.book+json")
        }

        test("round-trip a root value class through its underlying value") {
            val format = jsonFormat<ShelfId>()

            format.schema shouldBe ScalarSchema(SchemaType.STRING, name = ShelfId::class.qualifiedName)
            format.encode(ShelfId("s1")).decodeToString() shouldBe "\"s1\""
            format.decode("\"s1\"".encodeToByteArray()) shouldBe DecodeResult.Success(ShelfId("s1"))
            format.decode("1".encodeToByteArray()).failureMessage() shouldContain "$ must be a string"
        }

        test("encode boxed value classes as their underlying value") {
            val gson = GsonBuilder().withTapikTypes().create()
            gson.toJson(ShelfId("s1")) shouldBe "\"s1\""
            gson.fromJson("\"s1\"", ShelfId::class.java) shouldBe ShelfId("s1")
            gson.toJson(listOf(Tag("a"))) shouldBe "[\"a\"]"
        }
    })

private fun DecodeResult<*>.failureMessage(): String =
    (this as DecodeResult.Failure).errors.joinToString { error -> error.message }

private val BOOK_SCHEMA: ObjectSchema =
    ObjectSchema(
        linkedMapOf(
            "title" to SchemaProperty(ScalarSchema(SchemaType.STRING), true),
            "pages" to SchemaProperty(ScalarSchema(SchemaType.INTEGER, "int32"), true)
        ),
        GsonBook::class.qualifiedName
    )

@JvmInline
value class ShelfId(
    val value: String
)

@JvmInline
value class Tag(
    val value: String
)

enum class Genre {
    @SerializedName("sci-fi")
    SCIENCE_FICTION,
    FANTASY
}

data class GsonBook(
    val title: String,
    val pages: Int
)

data class Shelf(
    val id: ShelfId,
    val label: String?,
    val genre: Genre,
    val tags: List<Tag>,
    val counts: Map<String, Int>,
    @Deprecated("Use catalogues")
    val books: List<GsonBook>
)

data class Renamed(
    val pageCount: Int,
    @SerializedName("explicit")
    val renamed: String
)

data class Node(
    val value: String,
    val children: List<Node>
)

data class Defaults(
    val required: String,
    val optional: String? = "fallback"
)

data class Counter(
    val count: Long
)

data class Annotated(
    @JsonAdapter(StringAdapterType::class)
    val value: String
)

data class AlternateNamed(
    @SerializedName(value = "title", alternate = ["name"])
    val title: String
)

data class OneWay(
    @Expose
    val id: String,
    @Expose(serialize = true, deserialize = false)
    val computed: String
)

data class Dated(
    val on: LocalDate
)

sealed interface Shape

data class Circle(
    val radius: Double
) : Shape

interface Named {
    val name: String
}

private object BookAdapter : TypeAdapter<GsonBook>() {
    override fun write(
        out: JsonWriter,
        value: GsonBook?
    ) {
        out.value(value?.title)
    }

    override fun read(reader: JsonReader): GsonBook = GsonBook(reader.nextString(), 0)
}

private object StringAdapter : TypeAdapter<String>() {
    override fun write(
        out: JsonWriter,
        value: String?
    ) {
        out.value(value?.uppercase())
    }

    override fun read(reader: JsonReader): String = reader.nextString()
}

class StringAdapterType : TypeAdapter<String>() {
    override fun write(
        out: JsonWriter,
        value: String?
    ) {
        out.value(value)
    }

    override fun read(reader: JsonReader): String = reader.nextString()
}

private object LocalDateAdapter : TypeAdapter<LocalDate>() {
    override fun write(
        out: JsonWriter,
        value: LocalDate?
    ) {
        out.value(value?.toString())
    }

    override fun read(reader: JsonReader): LocalDate = LocalDate.parse(reader.nextString())
}
