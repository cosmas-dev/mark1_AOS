package com.cosmasbio.mark1.data.reading

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.cosmasbio.mark1.model.reading.ReadingResultV1
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Storage boundary for v1 reading JSON and its evidence. Wire bytes stay reproducible. */
internal class ProtectedReadingStore(
    context: Context,
    private val alias: String = "mark1.reading.v1",
) {
    private val dir = File(context.noBackupFilesDir, alias)
    private val keyMarker = File(dir, "key-created")

    private fun key(forWrite: Boolean): SecretKey = synchronized(lock) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(alias, null) as? SecretKey
        if (!forWrite) return@synchronized existing ?: throw UnrecoverableKeyException()
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create reading directory")
        if (existing == null && keyMarker.exists()) throw UnrecoverableKeyException()
        val key = existing ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
        if (!keyMarker.exists()) keyMarker.createNewFile()
        key
    }

    fun sealReading(captureId: String, json: String): ByteArray {
        require(ReadingResultV1.decode(json).captureId == captureId)
        return ReadingEnvelope.seal(key(true), "reading", captureId, json.toByteArray(Charsets.UTF_8))
    }

    fun openReading(captureId: String, blob: ByteArray): String =
        ReadingEnvelope.open(key(false), "reading", captureId, blob).toString(Charsets.UTF_8)

    fun sealInput(id: String, field: String, bytes: ByteArray): ByteArray =
        ReadingEnvelope.seal(key(true), "s0/$field", id, bytes)

    fun openInput(id: String, field: String, blob: ByteArray): ByteArray =
        ReadingEnvelope.open(key(false), "s0/$field", id, blob)

    fun writeEvidence(captureId: String, bytes: ByteArray) = synchronized(lock) {
        val blob = ReadingEnvelope.seal(key(true), "evidence", captureId, bytes)
        val file = evidenceFile(captureId)
        val stream = file.startWrite()
        try {
            stream.write(blob)
            file.finishWrite(stream)
        } catch (e: Throwable) {
            file.failWrite(stream)
            throw e
        }
    }

    fun readEvidence(captureId: String): ByteArray = synchronized(lock) {
        ReadingEnvelope.open(key(false), "evidence", captureId, evidenceFile(captureId).readFully())
    }

    private fun evidenceFile(id: String): AtomicFile {
        val name = MessageDigest.getInstance("SHA-256").digest(id.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return AtomicFile(File(dir, "$name.gcm"))
    }

    private companion object {
        val lock = Any()
    }
}

/** Layout: version, 96-bit generated IV, ciphertext including the 128-bit tag. */
internal object ReadingEnvelope {
    private const val VERSION: Byte = 1
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128

    fun seal(key: SecretKey, purpose: String, captureId: String, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_SIZE)
        cipher.updateAAD(aad(purpose, captureId))
        return byteArrayOf(VERSION) + cipher.iv + cipher.doFinal(plain)
    }

    fun open(key: SecretKey, purpose: String, captureId: String, blob: ByteArray): ByteArray {
        require(blob.size >= 1 + IV_SIZE + TAG_BITS / 8 && blob[0] == VERSION)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, blob, 1, IV_SIZE))
        cipher.updateAAD(aad(purpose, captureId))
        return cipher.doFinal(blob, 1 + IV_SIZE, blob.size - 1 - IV_SIZE)
    }

    private fun aad(purpose: String, captureId: String): ByteArray {
        require(captureId.isNotBlank())
        return "mark1/1/$purpose/$captureId".toByteArray(Charsets.UTF_8)
    }
}
