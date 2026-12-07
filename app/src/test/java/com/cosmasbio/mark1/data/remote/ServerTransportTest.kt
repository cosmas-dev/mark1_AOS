package com.cosmasbio.mark1.data.remote

import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.data.sync.FailureKind
import com.cosmasbio.mark1.data.sync.classifyFailure
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class ServerTransportTest {
    @Test fun remoteAndReaderHttpAreRejectedBeforeAnyRequest() {
        for (host in listOf("d-free.cosmasbio.co", "192.168.0.1", "example.org")) {
            val error = assertThrows(InsecureServerUrlException::class.java) {
                ApiClient.create("http://$host")
            }
            assertEquals(FailureKind.ACTION_REQUIRED, classifyFailure(error))
        }
    }

    @Test fun loopbackUsesVariantPolicy() {
        for (host in listOf("localhost", "127.0.0.1")) {
            if (BuildConfig.DEBUG) ApiClient.create("http://$host:8787")
            else assertThrows(InsecureServerUrlException::class.java) { ApiClient.create("http://$host:8787") }
        }
    }

    @Test fun httpsClientDisallowsSchemeChangingRedirects() {
        lateinit var configured: OkHttpClient.Builder
        ApiClient.create("https://d-free.cosmasbio.co") { configured = it }
        assertFalse(configured.build().followSslRedirects)
    }
}
