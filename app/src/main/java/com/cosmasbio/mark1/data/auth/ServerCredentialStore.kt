package com.cosmasbio.mark1.data.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 서버(Worker) 로그인에 쓰는 계정. [userId] 는 앱 로그인에 쓴 계정 ID(이메일)다. */
data class ServerCredential(val userId: String, val password: String)

/**
 * 앱에 로그인한 계정의 서버 로그인 정보 저장소.
 *
 * 서버 전송은 WorkManager 가 백그라운드에서 수행하므로 생체인증 없이 복호화할 수 있어야 한다.
 * 그래서 비밀번호는 평문이 아니라 Android Keystore 안의 키(기기 밖으로 꺼낼 수 없음)로
 * 암호화해서 저장한다. 로그인 성공 시마다 마지막으로 로그인한 계정으로 덮어쓴다.
 *
 * 서버가 발급한 액세스 토큰과 리프레시 토큰도 함께 보관한다. 액세스 토큰은 만료 전까지 재사용하고,
 * 만료되면 리프레시 토큰으로 새 토큰을 받는다(비밀번호로 다시 로그인하지 않음).
 * 계정이 바뀌면(= [save] 호출) 이전 토큰은 버린다.
 */
/** 토큰을 저장·조회하는 기능. 인증 세션이 필요로 하는 부분만 뽑아, 테스트에서는 메모리 구현으로 바꿔 끼운다. */
interface TokenStore {
    fun loadValidToken(userId: String): String?
    fun loadRefreshToken(userId: String): String?
    fun saveTokens(userId: String, accessToken: String, refreshToken: String, expiresInSeconds: Int): Boolean
    fun clearAccessToken()
    fun clearTokens()
}

class ServerCredentialStore(context: Context, prefsName: String = PREFS) : TokenStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun save(userId: String, password: String): Boolean = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey())
        }
        val encrypted = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_SECRET, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .remove(KEY_TOKEN).remove(KEY_TOKEN_IV).remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_REFRESH).remove(KEY_REFRESH_IV)
            .apply()
        true
    }.getOrElse {
        Log.w(TAG, "서버 로그인 정보 저장 실패", it)
        false
    }

    /** 저장된 계정. 없거나 복호화에 실패하면 null. */
    fun load(): ServerCredential? = runCatching {
        val userId = prefs.getString(KEY_USER_ID, null) ?: return null
        val secret = Base64.decode(prefs.getString(KEY_SECRET, null) ?: return null, Base64.NO_WRAP)
        val iv = Base64.decode(prefs.getString(KEY_IV, null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        }
        ServerCredential(userId, String(cipher.doFinal(secret), Charsets.UTF_8))
    }.getOrElse {
        Log.w(TAG, "서버 로그인 정보 복호화 실패", it)
        null
    }

    /**
     * 서버가 발급한 토큰을 저장한다.
     * @param expiresInSeconds 액세스 토큰 유효 시간(초). 0 이하면 만료를 알 수 없어 저장하지 않는다.
     * @param refreshToken 액세스 토큰을 다시 받을 때 쓰는 토큰. 비어 있으면 저장하지 않는다.
     */
    override fun saveTokens(userId: String, accessToken: String, refreshToken: String, expiresInSeconds: Int): Boolean {
        if (expiresInSeconds <= 0 || userId != userId()) return false
        return runCatching {
            val editor = prefs.edit()
            putEncrypted(editor, KEY_TOKEN, KEY_TOKEN_IV, accessToken)
            editor.putLong(KEY_TOKEN_EXPIRES_AT, System.currentTimeMillis() + expiresInSeconds * 1000L)
            if (refreshToken.isNotBlank()) putEncrypted(editor, KEY_REFRESH, KEY_REFRESH_IV, refreshToken)
            else editor.remove(KEY_REFRESH).remove(KEY_REFRESH_IV)
            editor.apply()
            true
        }.getOrElse {
            Log.w(TAG, "토큰 저장 실패", it)
            false
        }
    }

    /** 아직 유효한 저장 액세스 토큰. 없거나 만료(여유 [TOKEN_MARGIN_MS] 포함)됐으면 null. */
    override fun loadValidToken(userId: String): String? = runCatching {
        if (userId != userId()) return null
        val expiresAt = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L)
        if (System.currentTimeMillis() + TOKEN_MARGIN_MS >= expiresAt) return null
        getDecrypted(KEY_TOKEN, KEY_TOKEN_IV)
    }.getOrElse {
        Log.w(TAG, "토큰 복호화 실패", it)
        null
    }

    /** 저장된 리프레시 토큰. 액세스 토큰이 만료돼도 이걸로 새 토큰을 받을 수 있다. */
    override fun loadRefreshToken(userId: String): String? = runCatching {
        if (userId != userId()) return null
        getDecrypted(KEY_REFRESH, KEY_REFRESH_IV)
    }.getOrElse {
        Log.w(TAG, "리프레시 토큰 복호화 실패", it)
        null
    }

    /** 액세스 토큰만 버린다(서버가 401 로 거부). 리프레시 토큰은 남겨 새 토큰 발급에 쓴다. */
    override fun clearAccessToken() {
        prefs.edit().remove(KEY_TOKEN).remove(KEY_TOKEN_IV).remove(KEY_TOKEN_EXPIRES_AT).apply()
    }

    /** 액세스·리프레시 토큰을 모두 버린다(리프레시도 거부됨 → 다시 로그인). */
    override fun clearTokens() {
        prefs.edit()
            .remove(KEY_TOKEN).remove(KEY_TOKEN_IV).remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_REFRESH).remove(KEY_REFRESH_IV)
            .apply()
    }

    private fun putEncrypted(editor: android.content.SharedPreferences.Editor, key: String, ivKey: String, plain: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        editor.putString(key, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(ivKey, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
    }

    private fun getDecrypted(key: String, ivKey: String): String? {
        val secret = Base64.decode(prefs.getString(key, null) ?: return null, Base64.NO_WRAP)
        val iv = Base64.decode(prefs.getString(ivKey, null) ?: return null, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        }
        return String(cipher.doFinal(secret), Charsets.UTF_8)
    }

    /** 저장된 계정 ID. 비밀번호 복호화 없이 읽는다. */
    fun userId(): String? = prefs.getString(KEY_USER_ID, null)

    fun clear() {
        prefs.edit().clear().apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private companion object {
        const val TAG = "ServerCredentialStore"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "mark1_server_credential"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val PREFS = "mark1_server_credential"
        const val KEY_USER_ID = "user_id"
        const val KEY_SECRET = "secret"
        const val KEY_IV = "iv"
        const val KEY_TOKEN = "token"
        const val KEY_TOKEN_IV = "token_iv"
        const val KEY_TOKEN_EXPIRES_AT = "token_expires_at"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_REFRESH_IV = "refresh_token_iv"

        /** 만료 직전에 쓰다 실패하지 않도록 두는 여유 시간. */
        const val TOKEN_MARGIN_MS = 60_000L
    }
}
