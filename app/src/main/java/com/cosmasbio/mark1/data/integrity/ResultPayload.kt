package com.cosmasbio.mark1.data.integrity

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Persist the encoded string, not just the fields: retries must use the original bytes. */
@Serializable
data class ResultPayload(
    val schemaVersion: Int = 2,
    val rendererVersion: Int = 1,
    val appVersion: String,
    val captureId: String,
    val uploadId: String = "",
    val issuerId: String,
    @Serializable(with = DecimalSequenceSerializer::class) val resultSequence: Long,
    val resultSerial: String,
    val capturedAtUtc: String,
    val resultCreatedAtUtc: String,
    val displayTimeZone: String,
    val displayTimeText: String,
    val sourceImageSha256: String,
    val localDeviceLabel: String,
    val localTestType: String,
    val channelName: String?,
    val cPosition: Int?,
    val tPosition: Int?,
    val tDetected: Boolean?,
    val tWeak: Boolean?,
    val h1SplitValid: Boolean?,
) {
    fun canonical(): String = codec.encodeToString(this)

    companion object {
        private val codec = Json { encodeDefaults = true; explicitNulls = true }
        fun decode(canonical: String): ResultPayload = codec.decodeFromString(canonical)
    }
}

object ResultSerialGenerator {
    fun next(previous: Long): Long {
        require(previous >= 0 && previous < Long.MAX_VALUE) { "Result sequence exhausted" }
        return previous + 1
    }

    fun serial(issuerId: String, sequence: Long): String {
        val compact = java.util.UUID.fromString(issuerId).toString().replace("-", "")
        require(sequence > 0)
        return "DF-$compact-${sequence.toString().padStart(5, '0')}"
    }
}

/** Decimal strings preserve sequence values beyond JavaScript's safe integer range. */
object DecimalSequenceSerializer : kotlinx.serialization.KSerializer<Long> {
    override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor("DecimalSequence", kotlinx.serialization.descriptors.PrimitiveKind.STRING)
    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: Long) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): Long {
        val value = (decoder as kotlinx.serialization.json.JsonDecoder).decodeJsonElement()
        return (value as kotlinx.serialization.json.JsonPrimitive).content.toLong()
    }
}
