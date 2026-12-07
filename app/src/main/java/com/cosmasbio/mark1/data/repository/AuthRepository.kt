package com.cosmasbio.mark1.data.repository

import com.cosmasbio.mark1.data.auth.PasswordHasher
import com.cosmasbio.mark1.data.local.AccountEntity
import com.cosmasbio.mark1.data.local.Mark1Database
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface LoginResult {
    data class Success(
        val accountId: String,
        val displayName: String,
        /** 서버 로그인에 쓰는 계정 ID(정규화된 이메일). */
        val userId: String,
    ) : LoginResult
    data object InvalidCredentials : LoginResult
}

/**
 * 로그인 계정 저장소.
 *
 * 비밀번호는 PBKDF2 해시로만 보관하며, 평문은 검증 순간에만 메모리에 존재한다.
 */
class AuthRepository(private val db: Mark1Database) {

    /**
     * 테스트 계정이 없으면 생성한다. 이미 있으면 아무것도 하지 않는다.
     *
     * 주의: 아래 비밀번호는 소스에 그대로 들어가므로 APK 를 뜯으면 확인할 수 있다.
     * 개발/시연용으로만 사용하고, 실제 배포 전에는 서버 인증으로 교체해야 한다.
     */
    suspend fun seedTestAccountIfMissing() = withContext(Dispatchers.IO) {
        val dao = db.accountDao()
        if (dao.findByEmail(TEST_EMAIL) != null) return@withContext

        val salt = PasswordHasher.newSalt()
        dao.insert(
            AccountEntity(
                accountId = UUID.randomUUID().toString(),
                email = TEST_EMAIL,
                displayName = "COSMAS",
                passwordHash = PasswordHasher.hash(TEST_PASSWORD, salt),
                passwordSalt = salt,
                passwordIterations = PasswordHasher.DEFAULT_ITERATIONS,
                createdAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun login(email: String, password: String): LoginResult = withContext(Dispatchers.IO) {
        val normalizedEmail = email.trim().lowercase(Locale.ROOT)
        val account = db.accountDao().findByEmail(normalizedEmail)

        if (account == null) {
            // 계정이 없을 때 즉시 실패시키면 응답 시간 차이로 가입 여부가 드러난다.
            // 동일한 비용의 해시를 한 번 수행해 타이밍을 맞춘다.
            PasswordHasher.hash(password, DUMMY_SALT)
            return@withContext LoginResult.InvalidCredentials
        }

        val matched = PasswordHasher.verify(
            password = password,
            salt = account.passwordSalt,
            iterations = account.passwordIterations,
            expectedHash = account.passwordHash,
        )
        if (!matched) return@withContext LoginResult.InvalidCredentials

        db.accountDao().updateLastLogin(account.accountId, System.currentTimeMillis())
        LoginResult.Success(account.accountId, account.displayName, normalizedEmail)
    }

    /**
     * 서버가 로그인을 인정한 계정을 앱 계정으로 등록한다(이미 있으면 비밀번호 해시를 서버 값에 맞춘다).
     * 이후 같은 계정은 오프라인에서도 앱 로그인이 된다. 비밀번호는 해시로만 보관한다.
     */
    suspend fun upsertServerAccount(userId: String, password: String): LoginResult.Success = withContext(Dispatchers.IO) {
        val normalized = userId.trim().lowercase(Locale.ROOT)
        val salt = PasswordHasher.newSalt()
        val hash = PasswordHasher.hash(password, salt)
        val now = System.currentTimeMillis()
        val existing = db.accountDao().findByEmail(normalized)
        if (existing != null) {
            db.accountDao().updatePassword(existing.accountId, hash, salt, PasswordHasher.DEFAULT_ITERATIONS, now)
            return@withContext LoginResult.Success(existing.accountId, existing.displayName, normalized)
        }
        val displayName = normalized.substringBefore('@')
        val accountId = UUID.randomUUID().toString()
        db.accountDao().insert(
            AccountEntity(
                accountId = accountId,
                email = normalized,
                displayName = displayName,
                passwordHash = hash,
                passwordSalt = salt,
                passwordIterations = PasswordHasher.DEFAULT_ITERATIONS,
                createdAt = now,
                lastLoginAt = now,
            )
        )
        LoginResult.Success(accountId, displayName, normalized)
    }

    private companion object {
        const val TEST_EMAIL = "info@cosmasbio.com"
        const val TEST_PASSWORD = "Cosmasbio0222!"

        /** 계정이 없을 때 타이밍을 맞추기 위한 더미 salt. */
        const val DUMMY_SALT = "AAAAAAAAAAAAAAAAAAAAAA=="
    }
}
