package dev.akif.tapik.test.fixtures.documentation

import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonWriter
import dev.akif.tapik.DecodeResult
import dev.akif.tapik.ObjectSchema
import dev.akif.tapik.ScalarSchema
import dev.akif.tapik.SchemaType
import dev.akif.tapik.format.gson.GsonSchemaRegistry
import dev.akif.tapik.format.gson.jsonBody
import dev.akif.tapik.format.gson.withTapikValueClasses
import dev.akif.tapik.test.fixtures.library.Book
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.time.LocalDate

class GsonFormatExamplesSpec :
    FunSpec({
        test("configure a Gson body with a supplied Gson instance") {
            // tag::gson-body[]
            val gson =
                GsonBuilder()
                    .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
                    .withTapikValueClasses()
                    .create()

            val bookBody = jsonBody<Book>(format = gson)
            // end::gson-body[]

            val schema = bookBody.format.schema.shouldBeInstanceOf<ObjectSchema>()
            schema.properties.keys.toList() shouldBe listOf("id", "title", "authors")
            val missingTitle = bookBody.format.decode("""{"id":"b1","authors":[]}""".encodeToByteArray())
            (missingTitle as DecodeResult.Failure).errors.single().message shouldContain "$.title is required"
        }

        test("register a schema for a type with a custom Gson adapter") {
            // tag::gson-schema-registry[]
            val gson =
                GsonBuilder()
                    .registerTypeAdapter(LocalDate::class.java, IsoLocalDateAdapter)
                    .withTapikValueClasses()
                    .create()
            val registry =
                GsonSchemaRegistry.Default
                    .withSchema<LocalDate>(ScalarSchema(SchemaType.STRING, format = "date"))

            val dueBody = jsonBody<Due>(format = gson, registry = registry)
            // end::gson-schema-registry[]

            val schema = dueBody.format.schema.shouldBeInstanceOf<ObjectSchema>()
            schema.properties.getValue("on").schema shouldBe ScalarSchema(SchemaType.STRING, format = "date")
        }
    })

private data class Due(
    val on: LocalDate
)

private object IsoLocalDateAdapter : TypeAdapter<LocalDate>() {
    override fun write(
        out: JsonWriter,
        value: LocalDate?
    ) {
        out.value(value?.toString())
    }

    override fun read(reader: JsonReader): LocalDate = LocalDate.parse(reader.nextString())
}
