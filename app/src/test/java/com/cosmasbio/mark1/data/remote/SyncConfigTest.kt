package com.cosmasbio.mark1.data.remote

import com.cosmasbio.mark1.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConfigTest {
    @Test fun 승인된_원격_도메인은_https만_허용한다() {
        assertTrue(SyncConfig.isApprovedServerUrl("https://d-free.cosmasbio.co"))
        assertTrue(SyncConfig.isApprovedServerUrl("https://d-free.cosmasbio.co/"))
        assertTrue(SyncConfig.isApprovedServerUrl("https://D-FREE.cosmasbio.co/api/v1"))
        assertFalse(SyncConfig.isApprovedServerUrl("http://d-free.cosmasbio.co"))
    }

    @Test fun 로컬은_localhost와_127_0_0_1만_허용한다() {
        assertEquals(BuildConfig.DEBUG, SyncConfig.isApprovedServerUrl("http://localhost:8787"))
        assertEquals(BuildConfig.DEBUG, SyncConfig.isApprovedServerUrl("http://127.0.0.1:8787"))
        assertFalse(SyncConfig.isApprovedServerUrl("http://192.168.0.10:8787"))
        assertFalse(SyncConfig.isApprovedServerUrl("http://10.0.2.2:8787"))
    }

    @Test fun releaseRejectsHttpConfigurationBeforeSwitchingServers() {
        for (url in listOf("http://127.0.0.1:8787", "http://d-free.cosmasbio.co", " HTTP://other.invalid")) {
            if (!BuildConfig.DEBUG) assertThrows(InsecureServerUrlException::class.java) { SyncConfig.resolveServerUrl(url) }
        }
        assertEquals(SyncConfig.APPROVED_REMOTE_URL, SyncConfig.resolveServerUrl(SyncConfig.APPROVED_REMOTE_URL))
    }

    @Test fun 승인되지_않은_IP와_도메인은_허용하지_않는다() {
        listOf(
            "https://43-201-180-210.sslip.io",
            "https://cosmasbio.co",
            "https://evil.example.com",
            "https://d-free.cosmasbio.co.evil.com",
            "https://x.d-free.cosmasbio.co",
            "https://203.0.113.5",
            "not a url",
            "",
        ).forEach { assertFalse(it, SyncConfig.isApprovedServerUrl(it)) }
    }
}
