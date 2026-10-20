package com.cosmasbio.mark1.data.sync

import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.data.auth.ServerCredential

/**
 * [개발 빌드 전용] 대체 전송 계정.
 *
 * 앱에 로그인한 계정을 서버가 모르면(로그인 401) 그 계정으로는 검사 결과를 올릴 수 없다. 개발·시연 중에는
 * 어떤 계정으로 로그인하든 결과가 대시보드에 올라와야 하므로, 이때만 `local.properties` 의
 * `ADMIN_ID` / `ADMIN_PW` 로 대신 올린다. 값은 debug 빌드의 BuildConfig 에만 들어가고 release 빌드에서는 비어 있다.
 *
 * 한계: 서버 기록의 검사자(`user_id`)가 앱에 로그인한 계정이 아니라 이 대체 계정으로 남는다.
 * 운영에서는 사용자별 서버 계정으로 로그인하는 정상 경로를 쓰고 이 장치는 끈다.
 */
object SyncFallback {
    fun credential(): ServerCredential? {
        val id = BuildConfig.SYNC_FALLBACK_ID
        val password = BuildConfig.SYNC_FALLBACK_PASSWORD
        return if (id.isNotBlank() && password.isNotBlank()) ServerCredential(id.trim().lowercase(), password) else null
    }
}
