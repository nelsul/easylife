package com.nelsul.easylife.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** RFC 3339 times, with or without fractional seconds (Go writes them only when they aren't zero). */
object InstantSerializer : KSerializer<Instant> {
	override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)

	override fun deserialize(decoder: Decoder): Instant = parse(decoder.decodeString())

	override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(DateTimeFormatter.ISO_INSTANT.format(value))

	fun parse(s: String): Instant = OffsetDateTime.parse(s).toInstant()
}

/**
 * The API writes an item's fields (name, category, icon, quantity, unit) or a recipe's fields at the
 * top level of its object; the models keep them in a nested `fields` value, like iOS. This moves
 * [keys] into the property [nested] when reading, and back out when writing.
 */
open class FlatFieldsSerializer<T : Any>(serializer: KSerializer<T>, private val nested: String, private val keys: Set<String>) :
	JsonTransformingSerializer<T>(serializer) {
	override fun transformDeserialize(element: JsonElement): JsonElement {
		val o = element.jsonObject
		return JsonObject(o.filterKeys { it !in keys } + (nested to JsonObject(o.filterKeys { it in keys })))
	}

	override fun transformSerialize(element: JsonElement): JsonElement {
		val o = element.jsonObject
		val inner = (o[nested] as? JsonObject) ?: JsonObject(emptyMap())
		return JsonObject(o.filterKeys { it != nested } + inner)
	}
}
