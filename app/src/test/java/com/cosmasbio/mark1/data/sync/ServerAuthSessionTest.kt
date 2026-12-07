package com.cosmasbio.mark1.data.sync

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

class ServerAuthSessionTest {
    private lateinit var server: MockWebServer
    private lateinit var store: FakeTokenStore
    @Before fun setup() {
        server = MockWebServer().apply { start() }
        store = FakeTokenStore().apply { seed(Fixtures.USER, null, "refresh-kept") }
    }
    @After fun close() { server.shutdown() }

    @Test fun refresh_403_preserves_refresh_token_and_server_code_without_password_login() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403)
            .setBody("""{"error":{"code":"ACCOUNT_RESET_REQUIRED","message":"Reset required"}}"""))
        val error = runCatching { Harness.create(server, store).session.current() }.exceptionOrNull()
        assertTrue(error is ServerHttpException)
        assertEquals("ACCOUNT_RESET_REQUIRED", (error as ServerHttpException).errorCode)
        assertEquals(FailureKind.ACTION_REQUIRED, classifyFailure(error))
        assertEquals("refresh-kept", store.refresh)
        assertEquals(1, server.requestCount)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }

    @Test fun login_403_keeps_permission_error_instead_of_invalid_credentials() = runBlocking {
        store.seed(Fixtures.USER, null, null)
        server.enqueue(MockResponse().setResponseCode(403)
            .setBody("""{"error":{"code":"ROLE_FORBIDDEN"}}"""))
        val error = runCatching { Harness.create(server, store).session.current() }.exceptionOrNull()
        assertTrue(error is ServerHttpException)
        assertEquals("ROLE_FORBIDDEN", (error as ServerHttpException).errorCode)
        assertEquals(FailureKind.ACTION_REQUIRED, classifyFailure(error))
        assertEquals(1, server.requestCount)
    }

    @Test fun only_refresh_400_and_401_fall_back_to_login() = runBlocking {
        for (code in listOf(400, 401)) {
            store.seed(Fixtures.USER, null, "expired")
            server.enqueue(MockResponse().setResponseCode(code))
            server.enqueue(MockResponse().setBody("""{"access_token":"new-access","refresh_token":"new-refresh","expires_in":3600}"""))
            assertEquals("new-access", Harness.create(server, store).session.current().accessToken)
            assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
            assertEquals("/api/v1/auth/login", server.takeRequest().path)
        }
    }

    @Test fun other_refresh_errors_never_discard_session_or_fall_back_to_login() = runBlocking {
        for (code in listOf(404, 429, 500, 503)) {
            store.seed(Fixtures.USER, null, "refresh-kept")
            val before = server.requestCount
            server.enqueue(MockResponse().setResponseCode(code))
            val error = runCatching { Harness.create(server, store).session.current() }.exceptionOrNull()
            assertEquals(code, (error as ServerHttpException).code)
            assertEquals("refresh-kept", store.refresh)
            assertEquals(1, server.requestCount - before)
        }
    }
}
