package com.cosmasbio.mark1.data.integrity

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object IntegrityHasher {
    fun sha256(text: String): String = text.byteInputStream(Charsets.UTF_8).use(::sha256)
    fun sha256(file: File): String = file.inputStream().use(::sha256)
    fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
