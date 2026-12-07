package com.cosmasbio.mark1.data.integrity

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.cosmasbio.mark1.data.local.ResultStatus
import com.cosmasbio.mark1.model.CaptureResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

object ResultGalleryExporter {
    suspend fun save(context: Context, result: CaptureResult) = withContext(Dispatchers.IO) {
        check(result.resultStatus == ResultStatus.READY) { "Result image is not ready" }
        val serial = requireNotNull(result.resultSerial)
        require(Regex("DF-[0-9a-f]{32}-[0-9]{5,}").matches(serial)) { "Invalid result serial" }
        val source = ResultImageProcessor.verifiedFile(result.resultImagePath, result.resultSha256)
        copyPng(context, serial, requireNotNull(result.resultSha256)) { source.inputStream() }
        Unit
    }

    internal suspend fun saveReading(context: Context, captureId: String, revision: Int, png: ByteArray): Uri =
        withContext(Dispatchers.IO) {
            require(captureId.isNotBlank() && revision > 0)
            val fileId = if (captureId.matches(Regex("[a-zA-Z0-9_-]{1,100}"))) captureId
                else IntegrityHasher.sha256(captureId.byteInputStream())
            copyPng(context, "reading-$fileId-r$revision", IntegrityHasher.sha256(png.inputStream())) { png.inputStream() }
        }

    private suspend fun copyPng(context: Context, name: String, hash: String, open: () -> InputStream): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/COSMAS")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
            try {
                requireNotNull(resolver.openOutputStream(uri)).use { output ->
                    open().use { it.copyTo(output) }
                }
                val copiedHash = requireNotNull(resolver.openInputStream(uri)).use(IntegrityHasher::sha256)
                check(copiedHash == hash) { "Saved image hash mismatch" }
                currentCoroutineContext().ensureActive()
                check(resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null) == 1)
                uri
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val directory = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "COSMAS")
            check(directory.isDirectory || directory.mkdirs())
            // Never truncate an existing gallery copy when the user saves again.
            var destination = File(directory, "$name.png")
            var suffix = 1
            while (!destination.createNewFile()) destination = File(directory, "${name}_${suffix++}.png")
            try {
                open().use { input -> destination.outputStream().use { input.copyTo(it) } }
                check(IntegrityHasher.sha256(destination) == hash) { "Saved image hash mismatch" }
                currentCoroutineContext().ensureActive()
                MediaScannerConnection.scanFile(context, arrayOf(destination.path), arrayOf("image/png"), null)
                Uri.fromFile(destination)
            } catch (e: Throwable) {
                destination.delete()
                throw e
            }
        }
    }
}
