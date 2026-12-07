package com.cosmasbio.mark1.data.sync

import com.cosmasbio.mark1.data.local.CaptureEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/** Keep the actual JSON strings, including raw_json and canonical payload whitespace, across app restarts. */
@Serializable
internal data class UploadSnapshot(
    val version: Int = 1,
    val captureId: String,
    val uploadId: String,
    val userId: String,
    val imagePath: String,
    val imageSha256: String,
    val resultImagePath: String?,
    val resultSha256: String?,
    val imageRole: String,
    val payloadCanonical: String?,
    val person: String?,
    val metadata: String,
    val analysis: String?,
) {
    fun encode(): String = Json.encodeToString(this)

    fun validate(capture: CaptureEntity, userId: String, dual: Boolean) {
        val contract = runCatching { Json.parseToJsonElement(metadata).jsonObject["contract_version"]?.jsonPrimitive?.content }.getOrElse {
            throw ServerContractException("Saved upload metadata is invalid; original data retained")
        }
        if (version != 1 || captureId != capture.captureId || uploadId != capture.uploadId || this.userId != userId ||
            imagePath != capture.localImagePath || imageSha256 != capture.imageSha256 ||
            resultImagePath != capture.resultImagePath || resultSha256 != capture.resultSha256 ||
            imageRole != capture.imageRole || payloadCanonical != capture.payloadCanonical ||
            contract != "dual-image-v2".takeIf { dual }) {
            throw ServerContractException("Saved upload does not match this account, transfer ID or image bundle")
        }
    }

    companion object {
        fun decode(raw: String): UploadSnapshot = try {
            if (raw.isEmpty()) throw ServerContractException(
                "Original request unavailable for this older upload; compare with the server receipt before retrying")
            Json.decodeFromString<UploadSnapshot>(raw)
        } catch (e: ServerContractException) {
            throw e
        } catch (e: Exception) {
            throw ServerContractException("Saved upload request is invalid; original data retained")
        }
    }
}

internal fun String.jsonRequestBody() = toRequestBody("application/json; charset=utf-8".toMediaType())
