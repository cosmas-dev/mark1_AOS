package com.cosmasbio.mark1.data.reading

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.os.ParcelFileDescriptor
import android.content.pm.ApplicationInfo
import android.database.sqlite.SQLiteDatabase
import android.security.NetworkSecurityPolicy
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.remote.ApiClient
import com.cosmasbio.mark1.data.remote.InsecureServerUrlException
import com.cosmasbio.mark1.BuildConfig
import com.cosmasbio.mark1.R
import com.cosmasbio.mark1.model.reading.ReadingResultV1
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.xmlpull.v1.XmlPullParser

class StorageProtectionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun dbAndEvidenceSurviveReopenAndKeyLossPreservesCiphertext() {
        val alias = "test.reading." + UUID.randomUUID()
        val directory = File(context.noBackupFilesDir, alias)
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val json = instrumentation.context.assets.open("result.json").use { it.readBytes().decodeToString() }
        val id = ReadingResultV1.decode(json).captureId
        val evidence = """{"x":144,"y":31}""".encodeToByteArray()
        val dbName = "$alias.db"
        try {
            val writer = ProtectedReadingStore(context, alias)
            val blob = writer.sealReading(id, json)
            assertFalse(blob.decodeToString().contains("capture_id"))
            assertFalse(blob.contentEquals(writer.sealReading(id, json)))
            context.openOrCreateDatabase(dbName, 0, null).use { db ->
                db.execSQL("CREATE TABLE readings (payload BLOB NOT NULL)")
                db.execSQL("INSERT INTO readings VALUES (?)", arrayOf(blob))
            }
            writer.writeEvidence(id, evidence)
            val file = directory.listFiles()!!.single { it.extension == "gcm" }
            val original = file.readBytes()
            assertFalse(original.decodeToString().contains("\"x\""))
            val reader = ProtectedReadingStore(context, alias)
            val saved = SQLiteDatabase.openDatabase(context.getDatabasePath(dbName).path, null,
                SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT payload FROM readings", null).use { it.moveToFirst(); it.getBlob(0) }
            }
            assertEquals(json, reader.openReading(id, saved))
            assertArrayEquals(evidence, reader.readEvidence(id))
            assertNull(keyStore.getKey(alias, null).encoded)
            assertThrows(GeneralSecurityException::class.java) { reader.openReading("other", saved) }
            assertThrows(GeneralSecurityException::class.java) { reader.openReading(id, original) }
            val changed = saved.clone().apply { this[lastIndex] = (last().toInt() xor 1).toByte() }
            assertThrows(GeneralSecurityException::class.java) { reader.openReading(id, changed) }

            keyStore.deleteEntry(alias)
            assertThrows(UnrecoverableKeyException::class.java) { reader.openReading(id, saved) }
            assertThrows(UnrecoverableKeyException::class.java) { reader.readEvidence(id) }
            assertThrows(UnrecoverableKeyException::class.java) { reader.writeEvidence(id, byteArrayOf()) }
            assertThrows(UnrecoverableKeyException::class.java) { reader.sealReading(id, json) }
            assertArrayEquals(original, file.readBytes())
            assertFalse(keyStore.containsAlias(alias))
        } finally {
            keyStore.deleteEntry(alias)
            context.deleteDatabase(dbName)
            directory.deleteRecursively()
        }
    }

    @Test fun androidRestoreSkipsExamDatabaseAndEvidenceFiles() {
        val agent = object : BackupAgent() {
            init { attachBaseContext(context) }
            override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
            override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
        }
        val name = "restore-test-" + UUID.randomUUID()
        val source = File(context.cacheDir, name)
        val database = context.getDatabasePath("$name.db").canonicalFile
        val evidence = File(context.filesDir, "$name.gcm").canonicalFile
        try {
            source.writeText("synthetic backup content")
            for (destination in listOf(database, evidence)) {
                assertFalse(destination.exists())
                ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY).use {
                    agent.onRestoreFile(it, source.length(), destination, BackupAgent.TYPE_FILE, -1, 0)
                }
                assertFalse("Restore created an excluded file", destination.exists())
            }
        } finally {
            source.delete()
            database.delete()
            evidence.delete()
        }
    }

    @Test fun installedBackupAndNetworkRulesMatchVariant() {
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        val policy = NetworkSecurityPolicy.getInstance()
        assertFalse(policy.isCleartextTrafficPermitted("d-free.cosmasbio.co"))
        assertFalse(policy.isCleartextTrafficPermitted("192.168.0.1"))
        assertEquals(BuildConfig.DEBUG, policy.isCleartextTrafficPermitted("127.0.0.1"))
        if (!BuildConfig.DEBUG) {
            for (host in listOf("127.0.0.1", "localhost", "d-free.cosmasbio.co", "192.168.0.1")) {
                assertThrows(InsecureServerUrlException::class.java) { ApiClient.create("http://$host") }
            }
        }
        val domains = setOf("database", "file", "root", "sharedpref", "external",
            "device_root", "device_database", "device_file", "device_sharedpref")
        fun exclusions(res: Int): Map<String, Set<String>> {
            val groups = mutableMapOf<String, MutableSet<String>>()
            context.resources.getXml(res).use { xml ->
                var mode = ""
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType != XmlPullParser.START_TAG) continue
                    when (xml.name) {
                        "full-backup-content", "cloud-backup", "device-transfer" -> {
                            mode = xml.name
                            groups[mode] = mutableSetOf()
                        }
                        "exclude" -> {
                            assertEquals(".", xml.getAttributeValue(null, "path"))
                            groups.getValue(mode).add(xml.getAttributeValue(null, "domain"))
                        }
                    }
                }
            }
            return groups
        }
        assertEquals(mapOf("full-backup-content" to domains), exclusions(R.xml.backup_rules))
        assertEquals(mapOf("cloud-backup" to domains, "device-transfer" to domains),
            exclusions(R.xml.data_extraction_rules))
    }
}
