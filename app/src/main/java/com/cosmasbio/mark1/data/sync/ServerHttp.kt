package com.cosmasbio.mark1.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ResponseBody
import retrofit2.Response
import java.io.IOException

/** 서버가 2xx 가 아닌 응답을 준 경우. [code] 가 HTTP 상태 코드다. */
class ServerHttpException(
    val code: Int,
    /** 서버 오류 envelope 에서 읽은 짧은 설명. 없으면 null. 사용자 개인정보를 담지 않도록 길이를 제한한다. */
    val serverMessage: String?,
    /** `Retry-After`(초). 429/503 에서 서버가 알려준 대기 시간. */
    val retryAfterSeconds: Long?,
    /** 오류 envelope 의 `error.code`(예: `LOCAL_ONLY`, `INVALID_CREDENTIALS`). 없으면 null. */
    val errorCode: String? = null,
    val requestId: String? = null,
) : IOException("HTTP $code")

/** 2xx 인데 응답을 앱이 쓸 수 없는 경우(예: 로그인 응답에 access_token 이 없음). 서버 계약 불일치다. */
class ServerContractException(message: String) : IOException(message)

/** 성공(2xx) 응답. 본문은 모르는 필드·빈 본문·JSON 이 아닌 본문에도 깨지지 않게 느슨하게 읽는다. */
class ServerReply(val httpStatus: Int, val json: JsonObject?) {
    /** `202` 와 `review_required: true` 는 "검토 접수"다. 성공 완료도 실패도 아니다. */
    val reviewRequired: Boolean
        get() = json?.get("review_required")?.let { (it as? JsonPrimitive)?.booleanOrNull } == true

    /** 서버가 알려준 묶음 상태. 서버의 COMPLETE 는 "한 묶음 전송 완료"일 뿐 웹 검사 등록이 아니다. */
    val syncStatus: String? get() = json.stringOrNull("sync_status")

    /** 서버의 판독 상태(예: `uninterpreted`). 전송 완료와는 별개이며 응답에 있을 때만 값이 있다. */
    val interpretationStatus: String? get() = json.stringOrNull("interpretation_status")

    /** 서버가 준 접수 영수증 ID. */
    val receiptId: String? get() = json.stringOrNull("receipt_id")

    /** Return only field names and reasons so server values never enter device logs. */
    fun imageVerificationIssues(capture: com.cosmasbio.mark1.data.local.CaptureEntity, role: String = "WATERMARKED_RESULT", hash: String? = capture.imageSha256): List<String> = buildList {
        fun checkField(key: String, matches: Boolean) {
            if (json?.containsKey(key) != true) add("$key=missing")
            else if (!matches) add("$key=mismatch")
        }
        checkField("capture_id", json.stringOrNull("capture_id") == capture.captureId)
        checkField("upload_id", capture.uploadId != null && json.stringOrNull("upload_id") == capture.uploadId)
        checkField("image_role", json.stringOrNull("image_role") == role)
        checkField("integrity_status", json.stringOrNull("integrity_status") == "VERIFIED")
        checkField("image_sha256", json.stringOrNull("image_sha256") == hash)
        // The serial identifies the watermarked result, just as in the single-image LFA flow.
        // The deployed ORIGINAL receipt may omit it. Verify the original's IDs and bytes here;
        // uploadDual still requires the matching serial from /result-image before analysis.
        // A serial returned for either role must match (including an explicit null).
        if (role != "ORIGINAL" || json?.containsKey("result_serial") == true) {
            checkField("result_serial", capture.resultSerial != null && json.stringOrNull("result_serial") == capture.resultSerial)
        }
        val received = json?.get("image_received") as? JsonPrimitive
        checkField("image_received", received != null && !received.isString && received.booleanOrNull == true)
    }

    /** 서버가 R2 에 저장한 이미지 키(응답에 있을 때만). */
    val imageKey: String? get() = json.stringOrNull("image_key")

    private fun JsonObject?.stringOrNull(key: String): String? =
        this?.get(key)?.let { (it as? JsonPrimitive)?.contentOrNull }
}

/**
 * 로그용 요약. 서버가 알려준 상태 필드만 짧게 보여준다(요청 본문·토큰·개인정보 없음).
 * 예: `http=200 sync_status=COMPLETE review_required=false interpretation_status=uninterpreted result=null receipt=1faec2e2`
 */
fun ServerReply.summary(): String {
    val obj = json ?: return "http=$httpStatus (no body)"
    fun field(key: String): String? = obj[key]?.let { (it as? JsonPrimitive)?.contentOrNull ?: "null" }
    val parts = buildList {
        add("http=$httpStatus")
        listOf("sync_status", "review_required", "interpretation_status", "result").forEach { k -> field(k)?.let { add("$k=$it") } }
        field("receipt_id")?.let { add("receipt=${it.take(8)}") }
    }
    return parts.joinToString(" ")
}

private val lenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

/** 2xx 가 아니면 [ServerHttpException] 을 던지고, 2xx 면 [ServerReply] 로 돌려준다. */
fun Response<ResponseBody>.toReply(): ServerReply {
    if (!isSuccessful) {
        val text = runCatching { errorBody()?.string() }.getOrNull().orEmpty()
        throw ServerHttpException(
            code = code(),
            requestId = headers()["X-Request-Id"],
            serverMessage = extractErrorMessage(text),
            retryAfterSeconds = headers()["Retry-After"]?.trim()?.toLongOrNull(),
            errorCode = extractErrorCode(text),
        )
    }
    val text = runCatching { body()?.string() }.getOrNull().orEmpty()
    return ServerReply(code(), parseObject(text))
}

internal fun parseObject(text: String): JsonObject? =
    if (text.isBlank()) null
    else runCatching { lenientJson.parseToJsonElement(text).jsonObject }.getOrNull()

/**
 * 오류 응답에서 사람이 읽을 설명을 뽑는다. envelope 모양을 모르므로 흔한 형태
 * (`{"error":"..."}`, `{"error":{"message":"..."}}`, `{"message":"..."}`)만 시도하고, 실패하면 null 이다.
 */
internal fun extractErrorMessage(text: String): String? {
    val obj = parseObject(text) ?: return null
    val candidate = (obj["error"] as? JsonObject)?.get("message")
        ?: obj["message"]
        ?: obj["error"]
    return (candidate as? JsonPrimitive)?.contentOrNull?.take(120)
}

/** 오류 envelope(`{"error":{"code":"…"}}`)의 `error.code`. 없으면 null. */
internal fun extractErrorCode(text: String): String? {
    val obj = parseObject(text) ?: return null
    return ((obj["error"] as? JsonObject)?.get("code") as? JsonPrimitive)?.contentOrNull?.take(60)
}

/** 서버가 접속 주소를 허용하지 않을 때의 오류 코드. 앱 설정(서버 주소)이 틀린 것이므로 재시도해도 소용없다. */
const val ERROR_LOCAL_ONLY = "LOCAL_ONLY"

/** 실패의 성격. 이에 따라 재시도 · 중단 · 사용자 안내가 갈린다. */
enum class FailureKind {
    /** 네트워크 · 시간 초과 · 429 · 5xx. 같은 요청을 나중에 다시 보낸다. */
    TRANSIENT,

    /** 401. 토큰이 거부됐다. 갱신을 한 번 시도하고, 그래도 안 되면 로그인이 필요하다. */
    UNAUTHORIZED,

    /** 400/403/413/415 등. 같은 내용을 다시 보내도 소용없어서 자동 재시도하지 않고 사용자 조치를 안내한다. */
    ACTION_REQUIRED,

    /** 409. 같은 upload 에 다른 내용이 있다. 원본을 보존하고 새 ID 로 우회하지 않는다. */
    CONFLICT,
}

fun classifyFailure(e: Throwable): FailureKind = when (e) {
    is ServerHttpException -> when {
        // 승인되지 않은 IP·도메인으로 접속하면 서버가 503 LOCAL_ONLY 를 준다. 일시 장애가 아니라 주소 설정 오류다.
        e.code == 503 && e.errorCode == ERROR_LOCAL_ONLY -> FailureKind.ACTION_REQUIRED
        else -> classifyByStatus(e.code)
    }
    is com.cosmasbio.mark1.data.remote.InsecureServerUrlException,
    is ServerContractException -> FailureKind.ACTION_REQUIRED
    // 저장된 계정 정보가 로그인에서 거부됨 → 자동 재시도로는 해결되지 않고 다시 로그인해야 한다.
    is CredentialsRejectedException -> FailureKind.UNAUTHORIZED
    // 소켓 · DNS · 시간 초과 등 응답을 받지 못한 모든 입출력 오류.
    is IOException -> FailureKind.TRANSIENT
    else -> FailureKind.TRANSIENT
}

private fun classifyByStatus(code: Int): FailureKind = when (code) {
    401 -> FailureKind.UNAUTHORIZED
    409 -> FailureKind.CONFLICT
    408, 425, 429 -> FailureKind.TRANSIENT
    in 500..599 -> FailureKind.TRANSIENT
    in 400..499 -> FailureKind.ACTION_REQUIRED
    else -> FailureKind.TRANSIENT
}

/** 사용자·로그용 짧은 설명. 서버가 준 설명이 있으면 덧붙이되 요청 본문은 절대 포함하지 않는다. */
fun describeFailure(e: Throwable): String = when (e) {
    is ServerHttpException -> "HTTP ${e.code}" + (e.errorCode?.let { " [$it]" } ?: "") + (e.serverMessage?.let { ": $it" } ?: "")
    is ServerContractException -> "Server response format error: ${e.message}"
    else -> e.javaClass.simpleName
}
