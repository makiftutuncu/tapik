package dev.akif.tapik.format.gson

import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import dev.akif.tapik.SchemaType
import dev.akif.tapik.valuetypes.DecodeResult
import dev.akif.tapik.valuetypes.RefinementException
import java.io.IOException
import java.io.StringReader

/** Validates a parsed JSON tree against a derived Gson shape, keeping Kotlin nullability and JSON kinds intact. */
internal class GsonValidation(
    private val root: GsonShape,
    private val objects: Map<String, GsonShape.Object>
) {
    /**
     * Checks [element] against the derived shape.
     *
     * @throws IllegalArgumentException naming the JSON path of the first violation.
     */
    fun check(element: JsonElement) = check(element, root, "$")

    private fun check(
        element: JsonElement,
        shape: GsonShape,
        path: String
    ) {
        when (shape) {
            GsonShape.Any -> return
            is GsonShape.Nullable -> if (!element.isJsonNull) check(element, shape.shape, path)
            else -> {
                require(!element.isJsonNull) { "$path must not be null" }
                checkPresent(element, shape, path)
            }
        }
    }

    private fun checkPresent(
        element: JsonElement,
        shape: GsonShape,
        path: String
    ) {
        when (shape) {
            GsonShape.Any, is GsonShape.Nullable -> check(element, shape, path)
            is GsonShape.Scalar -> checkScalar(element, shape.type, path)
            is GsonShape.Enum -> {
                val value = element.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                require(value != null && value in shape.values) { "$path must be one of ${shape.values}" }
            }
            is GsonShape.Array -> {
                require(element.isJsonArray) { "$path must be an array" }
                element.asJsonArray.forEachIndexed { index, item -> check(item, shape.items, "$path[$index]") }
            }
            is GsonShape.Map -> {
                require(element.isJsonObject) { "$path must be an object" }
                element.asJsonObject.entrySet().forEach { (key, value) -> check(value, shape.values, "$path.$key") }
            }
            is GsonShape.Reference -> checkPresent(element, objects.getValue(shape.name), path)
            is GsonShape.Refined -> {
                checkPresent(element, shape.shape, path)
                val result = shape.adapter.decode(element)
                if (result is DecodeResult.Failure) throw RefinementException(result.errors)
            }
            is GsonShape.Object -> {
                require(element.isJsonObject) { "$path must be an object" }
                val members = element.asJsonObject
                shape.properties.forEach { property ->
                    val member = members.get(property.name)
                    val propertyPath = "$path.${property.name}"
                    if (member == null) {
                        require(!property.required) { "$propertyPath is required" }
                        members.add(property.name, JsonNull.INSTANCE)
                    } else {
                        check(member, property.shape, propertyPath)
                    }
                }
            }
        }
    }

    private fun checkScalar(
        element: JsonElement,
        type: SchemaType,
        path: String
    ) {
        val primitive = element.takeIf(JsonElement::isJsonPrimitive)?.asJsonPrimitive
        when (type) {
            SchemaType.STRING -> require(primitive?.isString == true) { "$path must be a string" }
            SchemaType.BOOLEAN -> require(primitive?.isBoolean == true) { "$path must be a boolean" }
            SchemaType.INTEGER, SchemaType.NUMBER -> require(primitive?.isNumber == true) { "$path must be a number" }
        }
    }
}

/**
 * Parses [bytes] as exactly one strict UTF-8 JSON document.
 *
 * @throws IllegalArgumentException when the document has trailing content.
 * @throws com.google.gson.JsonParseException when the JSON is malformed.
 */
internal fun parseStrictJson(bytes: ByteArray): JsonElement {
    val reader = JsonReader(StringReader(bytes.decodeToString(throwOnInvalidSequence = true)))
    reader.strictness = Strictness.STRICT
    val element = JsonParser.parseReader(reader)
    val end =
        try {
            reader.peek()
        } catch (failure: IOException) {
            throw IllegalArgumentException("JSON has trailing content", failure)
        }
    require(end == JsonToken.END_DOCUMENT) { "JSON has trailing content" }
    return element
}
