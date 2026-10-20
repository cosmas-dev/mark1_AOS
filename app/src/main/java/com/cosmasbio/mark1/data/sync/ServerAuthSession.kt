package com.cosmasbio.mark1.data.sync

import android.util.Log
import com.cosmasbio.mark1.data.auth.ServerCredential
import com.cosmasbio.mark1.data.auth.TokenStore
import com.cosmasbio.mark1.data.remote.ApiClient
import com.cosmasbio.mark1.data.remote.LoginRequestDto
import com.cosmasbio.mark1.data.remote.Mark1Api
import com.cosmasbio.mark1.data.remote.RefreshRequestDto
import com.cosmasbio.mark1.data.remote.TokenResponseDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** 인증 토큰이 붙은 API 와, 그 API 가 쓴 액세스 토큰(401 이 났을 때 어떤 토큰이 거부됐는지 구분하는 용도). */
class AuthorizedApi(val api: Mark1Api, val accessToken: String)

/** 업로드 로직이 인증 세션에서 필요로 하는 동작. 테스트에서는 가짜로 바꿔 끼운다. */
interface ServerAuth {
    /** 지금 쓸 수 있는 API. 저장된 토큰이 유효하면 그대로, 없거나 만료됐으면 갱신 · 로그인해서 만든다. */
    suspend fun current(): AuthorizedApi

    /** [rejected] 토큰이 401 로 거부됐을 때 새 토큰의 API 를 돌려준다. 동시에 여러 요청이 와도 갱신은 한 번만 한다. */
    suspend fun renewAfterUnauthorized(rejected: AuthorizedApi): AuthorizedApi
}

/**
 * 앱에 로그인한 계정의 서버 인증 세션.
 *
 * - 저장된 액세스 토큰이 유효하면 재사용하고(`expires_in` 기준), 만료되면 리프레시 토큰으로 갱신한다.
 * - 리프레시가 **영구적으로 거부**(400/401/403)됐을 때만 저장된 토큰을 버리고 비밀번호로 로그인한다.
 *   429 · 5xx · 네트워크 오류는 세션을 지우지 않고 그대로 던져서 나중에 다시 시도하게 한다.
 * - 로그인이 401/403 으로 거부되면(계정 정보가 맞지 않음) [CredentialsRejectedException] 을 던진다.
 * - 동시에 여러 곳에서 401 을 받아도 [refreshMutex] 로 갱신을 하나로 합친다.
 */
class ServerAuthSession(
    private val baseUrl: String,
    private val store: TokenStore,
    private val credential: ServerCredential,
    private val apiFactory: (baseUrl: String, token: String?) -> Mark1Api = ApiClient::create,
) : ServerAuth {

    override suspend fun current(): AuthorizedApi {
        val cached = store.loadValidToken(credential.userId)
        if (cached != null) return AuthorizedApi(apiFactory(baseUrl, cached), cached)
        return refreshMutex.withLock {
            // 기다리는 사이 다른 곳에서 이미 갱신했을 수 있다.
            val again = store.loadValidToken(credential.userId)
            if (again != null) AuthorizedApi(apiFactory(baseUrl, again), again) else renew()
        }
    }

    override suspend fun renewAfterUnauthorized(rejected: AuthorizedApi): AuthorizedApi =
        refreshMutex.withLock {
            // 이미 다른 요청이 새 토큰을 받아 두었다면 그 토큰을 쓴다(갱신 중복 방지).
            val latest = store.loadValidToken(credential.userId)
            if (latest != null && latest != rejected.accessToken) {
                AuthorizedApi(apiFactory(baseUrl, latest), latest)
            } else {
                store.clearAccessToken()
                renew()
            }
        }

    /** 리프레시 → (영구 거부일 때만) 로그인 순서로 새 토큰을 받는다. [refreshMutex] 안에서만 호출한다. */
    private suspend fun renew(): AuthorizedApi {
        val refreshToken = store.loadRefreshToken(credential.userId)
        if (refreshToken != null) {
            try {
                val reply = apiFactory(baseUrl, null).refresh(RefreshRequestDto(refreshToken)).toReply()
                return adopt(reply)
            } catch (e: ServerHttpException) {
                if (classifyFailure(e) == FailureKind.TRANSIENT) throw e
                // 400/401/403: 리프레시 토큰이 폐기·만료됐다. 이때만 토큰을 버리고 로그인한다.
                Log.i(TAG, "리프레시 토큰 거부(${e.code}) - 로그인으로 전환")
                store.clearTokens()
            }
        }
        try {
            val reply = apiFactory(baseUrl, null)
                .login(LoginRequestDto(userId = credential.userId, password = credential.password))
                .toReply()
            return adopt(reply)
        } catch (e: ServerHttpException) {
            if (e.code == 401 || e.code == 403) throw CredentialsRejectedException(e.code)
            throw e
        }
    }

    private fun adopt(reply: ServerReply): AuthorizedApi {
        val tokens = reply.toTokens()
        store.saveTokens(credential.userId, tokens.accessToken, tokens.refreshToken, tokens.expiresIn)
        return AuthorizedApi(apiFactory(baseUrl, tokens.accessToken), tokens.accessToken)
    }

    /** 서버 로그아웃을 시도한다(실패해도 호출한 쪽은 로컬 세션을 지운다). */
    suspend fun logout() {
        val token = store.loadValidToken(credential.userId) ?: return
        runCatching { apiFactory(baseUrl, token).logout().toReply() }
            .onFailure { Log.i(TAG, "서버 로그아웃 실패(${describeFailure(it)}) - 로컬 세션만 삭제") }
    }

    companion object {
        private const val TAG = "ServerAuthSession"

        /** 프로세스 안의 모든 요청이 공유하는 갱신 잠금. 동시 401 은 하나의 갱신으로 합쳐진다. */
        private val refreshMutex = Mutex()
    }
}

/** 토큰 응답(로그인·갱신)에서 토큰을 읽는다. `access_token` 이 없으면 서버 계약 불일치로 본다. */
internal fun ServerReply.toTokens(): TokenResponseDto {
    val obj = json ?: throw ServerContractException("토큰 응답 본문이 비어 있음")
    val access = obj["access_token"]?.jsonPrimitive?.contentOrNull
        ?: throw ServerContractException("access_token 이 없음")
    return TokenResponseDto(
        accessToken = access,
        refreshToken = obj["refresh_token"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        expiresIn = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 0,
    )
}

/**
 * 서버 로그인을 한 번 수행한다(앱 로그인 화면에서 서버 계정으로 들어올 때 사용).
 * 성공하면 토큰을, 서버가 거부하면 [ServerHttpException] 을, 네트워크 문제면 IOException 을 던진다.
 */
suspend fun serverLogin(
    baseUrl: String,
    userId: String,
    password: String,
    apiFactory: (baseUrl: String, token: String?) -> Mark1Api = ApiClient::create,
): TokenResponseDto =
    apiFactory(baseUrl, null).login(LoginRequestDto(userId = userId, password = password)).toReply().toTokens()

/** 로그인이 401/403 으로 거부됨: 저장된 계정 정보가 서버에서 유효하지 않다. 자동 재시도로 해결되지 않는다. */
class CredentialsRejectedException(val code: Int) : Exception("서버가 로그인을 거부함(HTTP $code)")
