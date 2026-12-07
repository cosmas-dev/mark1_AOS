package com.cosmasbio.mark1.data.integrity

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.util.UUID

/** noBackupFilesDir prevents normal backup/device-transfer from cloning the issuer. */
object InstallationIssuer {
    @Synchronized
    fun load(context: Context): String {
        val file = AtomicFile(File(context.noBackupFilesDir, "result-issuer"))
        if (file.baseFile.exists()) {
            // Do not silently replace a corrupt issuer while the old counter may still exist.
            return UUID.fromString(file.readFully().toString(Charsets.UTF_8)).toString()
        }
        val issuer = UUID.randomUUID().toString()
        val stream = file.startWrite()
        try {
            stream.write(issuer.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (e: Throwable) {
            file.failWrite(stream)
            throw e
        }
        return issuer
    }
}
