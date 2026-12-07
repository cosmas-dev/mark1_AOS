package com.cosmasbio.mark1.data.integrity

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class IntegrityTest {
    @Test fun sha256KnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", IntegrityHasher.sha256("abc"))
    }

    @Test fun sequenceDoesNotWrapOrTruncateIssuer() {
        val issuer = "550e8400-e29b-41d4-a716-446655440000"
        assertEquals("DF-550e8400e29b41d4a716446655440000-00042", ResultSerialGenerator.serial(issuer, 42))
        assertTrue(ResultSerialGenerator.serial(issuer, 100000).endsWith("-100000"))
        assertEquals(Long.MAX_VALUE, ResultSerialGenerator.next(Long.MAX_VALUE - 1))
        assertThrows(IllegalArgumentException::class.java) { ResultSerialGenerator.next(Long.MAX_VALUE) }
    }

    @Test fun canonicalHasFixedOrderExplicitNullsAndEscapesAcrossLocales() {
        val payload = ResultPayload(appVersion = "1", captureId = "id", issuerId = "issuer", resultSequence = 1,
            resultSerial = "serial", capturedAtUtc = "2026-10-27T00:00:00.000Z", resultCreatedAtUtc = "now",
            displayTimeZone = "Asia/Seoul", displayTimeText = "time", sourceImageSha256 = "hash",
            localDeviceLabel = "한글|\"\\\n", localTestType = "test", channelName = "green", cPosition = null,
            tPosition = 1, tDetected = false, tWeak = true, h1SplitValid = false)
        val expected = """{"schemaVersion":2,"rendererVersion":1,"appVersion":"1","captureId":"id","uploadId":"","issuerId":"issuer","resultSequence":"1","resultSerial":"serial","capturedAtUtc":"2026-10-27T00:00:00.000Z","resultCreatedAtUtc":"now","displayTimeZone":"Asia/Seoul","displayTimeText":"time","sourceImageSha256":"hash","localDeviceLabel":"한글|\"\\\n","localTestType":"test","channelName":"green","cPosition":null,"tPosition":1,"tDetected":false,"tWeak":true,"h1SplitValid":false}"""
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals(expected, payload.canonical())
            assertEquals(payload, ResultPayload.decode(expected))
            assertNotEquals(IntegrityHasher.sha256(expected), IntegrityHasher.sha256(payload.copy(tDetected = true).canonical()))
        } finally { Locale.setDefault(originalLocale) }
    }
}
