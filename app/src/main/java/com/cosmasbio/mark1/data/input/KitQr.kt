package com.cosmasbio.mark1.data.input

import java.nio.ByteBuffer
import java.time.LocalDate

internal class KitInputException(val reason: Reason) : IllegalArgumentException(reason.name) {
    enum class Reason { MALFORMED, UNKNOWN_LAYOUT, EXPIRED, UNSUPPORTED_PANEL, DUPLICATE, IMAGE }
}

internal data class KitQr(
    val wire: String, val lot: Long, val serial: Long, val manufactured: LocalDate,
    val expires: LocalDate, val panel: String, val calibration: Int,
) {
    companion object {
        private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"

        fun parse(wire: String, today: LocalDate, allowTestLayout: Boolean): KitQr =
            decode(wire, today, allowTestLayout)

        // Acquisition already enforced the date. Reopening an authenticated saved QR can happen after expiry.
        fun decodeCaptured(wire: String, allowTestLayout: Boolean): KitQr = decode(wire, null, allowTestLayout)

        private fun decode(wire: String, today: LocalDate?, allowTestLayout: Boolean): KitQr {
            fun fail(reason: KitInputException.Reason): Nothing = throw KitInputException(reason)
            if (wire.length != 38) fail(KitInputException.Reason.MALFORMED)
            val bytes = ByteBuffer.allocate(25)
            // The final group encodes one byte. Space is a valid digit, including at either end.
            for (i in wire.indices step 3) {
                val size = minOf(3, wire.length - i)
                var value = 0
                for (j in size - 1 downTo 0) {
                    val digit = ALPHABET.indexOf(wire[i + j])
                    if (digit < 0) fail(KitInputException.Reason.MALFORMED)
                    value = value * 45 + digit
                }
                if (size == 3 && value <= 65535) bytes.putShort(value.toShort())
                else if (size == 2 && value <= 255) bytes.put(value.toByte())
                else fail(KitInputException.Reason.MALFORMED)
            }
            bytes.flip()
            // 0xF0 is our synthetic test layout. No issuer layout has been confirmed.
            if (bytes.get().toInt() and 255 != 0xf0 || !allowTestLayout) fail(KitInputException.Reason.UNKNOWN_LAYOUT)
            val lot = Integer.toUnsignedLong(bytes.int)
            val epoch = LocalDate.of(2020, 1, 1)
            val manufactured = epoch.plusDays((bytes.short.toInt() and 65535).toLong())
            val expires = epoch.plusDays((bytes.short.toInt() and 65535).toLong())
            val panel = bytes.get().toInt() and 255
            val calibration = bytes.get().toInt() and 255
            var serial = 0L
            repeat(6) { serial = (serial shl 8) or (bytes.get().toLong() and 255) }
            if (expires < manufactured || (today != null && manufactured > today)) fail(KitInputException.Reason.MALFORMED)
            if (today != null && expires < today) fail(KitInputException.Reason.EXPIRED)
            if (panel != 1) fail(KitInputException.Reason.UNSUPPORTED_PANEL)
            return KitQr(wire, lot, serial, manufactured, expires, "THC-FYL-2", calibration)
        }
    }
}
