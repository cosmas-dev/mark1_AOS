package com.cosmasbio.mark1.data.remote

import android.content.Context
import android.util.Log
import com.cosmasbio.mark1.BuildConfig
import java.net.URI

/**
 * 서버 동기화 설정.
 *
 * 서버 로그인 계정은 여기 두지 않는다. 앱에 로그인한 계정(user_id)과 비밀번호를
 * [com.cosmasbio.mark1.data.auth.ServerCredentialStore] 에 암호화해 두고 전송 때 사용한다.
 *
 * **접속 주소는 승인된 곳만 쓴다.** 서버는 승인되지 않은 IP·도메인을 `503 LOCAL_ONLY` 로 거부한다.
 *  - 원격 개발: `https://d-free.cosmasbio.co` (API 는 `/api/v1`, 앱이 `api/v1/...` 을 붙인다)
 *  - 로컬 개발: `localhost` / `127.0.0.1` 만 허용. 실제 휴대전화에서는 PC 의 서버를 `adb reverse` 등으로 연결해야 한다.
 * 주소는 `local.properties` 의 `SYNC_BASE_URL`(도메인까지만)로 정하며, 비어 있으면 승인된 원격 주소를 쓴다.
 * 운영 빌드에서 HTTP를 지정하면 설정 오류로 중단한다. 그 외 미승인 주소는 승인된 원격 주소로 대체한다.
 * 로컬과 원격은 인증·데이터가 분리되어 있으므로, 주소를 바꾸면 그 환경의 계정으로 다시 로그인해야 한다.
 */
object SyncConfig {
    private const val TAG = "SyncConfig"
    private const val PREFS = "mark1_sync_config"
    private const val KEY_SERVER_URL = "server_url"

    /** 승인된 원격 개발 서버. */
    const val APPROVED_REMOTE_URL = "https://d-free.cosmasbio.co"

    private val approvedRemoteHost = "d-free.cosmasbio.co"
    private val approvedLocalHosts = setOf("localhost", "127.0.0.1")

    val DEFAULT_SERVER_URL: String =
        BuildConfig.SYNC_BASE_URL.ifBlank { APPROVED_REMOTE_URL }

    /** 앱이 서버로 요청을 보낼 base 주소. 승인되지 않은 주소는 쓰지 않고 승인된 원격 주소로 되돌린다. */
    fun serverUrl(context: Context): String {
        val candidate = prefs(context).getString(KEY_SERVER_URL, null) ?: DEFAULT_SERVER_URL
        val url = resolveServerUrl(candidate)
        if (url != candidate) Log.w(TAG, "승인되지 않은 서버 주소는 사용하지 않음 - 승인된 원격 주소로 대체")
        return url
    }

    internal fun resolveServerUrl(candidate: String): String {
        if (!BuildConfig.DEBUG && candidate.trimStart().startsWith("http:", ignoreCase = true)) {
            throw InsecureServerUrlException()
        }
        return if (isApprovedServerUrl(candidate)) candidate else APPROVED_REMOTE_URL
    }

    /** 승인된 주소인지: 원격은 https 의 승인 도메인, 로컬은 localhost / 127.0.0.1 만 허용한다. */
    internal fun isApprovedServerUrl(url: String): Boolean {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        return when {
            host == approvedRemoteHost -> scheme == "https"
            host in approvedLocalHosts -> scheme == "https" || (BuildConfig.DEBUG && scheme == "http")
            else -> false
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
