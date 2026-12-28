package mihon.data.discover.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.serializer

/** Reads a number as text. */
object LenientStringSerializer : JsonTransformingSerializer<String>(serializer<String>()) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        return if (element is JsonPrimitive && !element.isString) JsonPrimitive(element.content) else element
    }
}
