package com.cosmasbio.mark1.data.auth

import android.content.Context

/**
 * 이 기기에서 로그인에 성공한 이메일 기록(최근 순).
 * 한 기기를 여러 검사자가 함께 쓰므로, 로그인 화면에서 이메일을 매번 입력하지 않고 고를 수 있게 한다.
 * **이메일만 저장한다.** 비밀번호·토큰은 여기에 두지 않는다.
 */
class LoginHistoryStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 최근에 로그인한 이메일, 가장 최근 것이 먼저. */
    fun recent(): List<String> =
        prefs.getString(KEY_EMAILS, null)
            ?.split(SEPARATOR)
            ?.filter { it.isNotBlank() }
            .orEmpty()

    /** 로그인에 성공한 이메일을 맨 앞으로 올려 저장한다(중복은 하나로, 최대 [MAX_ENTRIES]개). */
    fun record(email: String): List<String> {
        val normalized = email.trim().lowercase(java.util.Locale.ROOT)
        if (normalized.isEmpty()) return recent()
        return save((listOf(normalized) + recent().filterNot { it == normalized }).take(MAX_ENTRIES))
    }

    fun remove(email: String): List<String> =
        save(recent().filterNot { it.equals(email.trim(), ignoreCase = true) })

    private fun save(list: List<String>): List<String> {
        prefs.edit().putString(KEY_EMAILS, list.joinToString(SEPARATOR)).apply()
        return list
    }

    private companion object {
        const val PREFS = "login_history"
        const val KEY_EMAILS = "emails"
        const val SEPARATOR = "\n" // 이메일에는 줄바꿈이 들어갈 수 없다
        const val MAX_ENTRIES = 8
    }
}
