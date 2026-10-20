package com.cosmasbio.mark1.data.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 본인 인증을 마쳤는지 기억하는 상태. 시연용이라 앱 프로세스가 살아 있는 동안만 유지한다
 * (앱을 완전히 종료하면 다시 인증을 거친다).
 *
 * 실제 본인 인증을 붙일 때는 6개월 유효기간과 함께 영구 저장소에 보관하도록 바꾼다.
 */
object IdentityVerificationState {
    var verified by mutableStateOf(false)
}
