package com.cosmasbio.mark1.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.cosmasbio.mark1.data.local.Mark1Database
import com.cosmasbio.mark1.data.repository.ExamRepository
import com.cosmasbio.mark1.model.PersonInfo
import com.cosmasbio.mark1.model.RegistrationLocation
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RegistrationLocationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun registrationSurvivesReopenAndUnrelatedEdits() = runBlocking {
        val name = "registration-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, Mark1Database::class.java, name).build()
        val first = RegistrationLocation("대한민국 · 경기도 · 수원시", 37.2636, 127.0286, 8f, 1795651200000)
        val info = PersonInfo(name = "Location Test", dateOfBirth = "01/01/1990", registrationLocation = first)
        try {
            val id = requireNotNull(ExamRepository(db).registerPerson(info))
            db.close()
            db = Room.databaseBuilder(context, Mark1Database::class.java, name).build()
            val repo = ExamRepository(db)
            assertEquals(first, repo.personInfo(id)!!.registrationLocation)
            repo.savePersonInfo(info.copy(email = "changed@example.com", registrationLocation = null), id)
            assertEquals(first, repo.personInfo(id)!!.registrationLocation)
            val second = first.copy(regionName = "", latitude = 37.26, capturedAt = first.capturedAt + 1000)
            assertEquals(id, repo.registerPerson(info.copy(registrationLocation = second)))
            assertEquals(second, repo.personInfo(id)!!.registrationLocation)
            assertEquals("changed@example.com", repo.personInfo(id)!!.email)
            val without = repo.registerPerson(PersonInfo(name = "Without location"))
            assertNull(repo.personInfo(without)!!.registrationLocation)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun versionEightMigrationPreservesPeopleWithoutInventingLocation() = runBlocking {
        val name = "registration-migration-${UUID.randomUUID()}.db"
        val schema = JSONObject(instrumentation.context.assets.open(
            "com.cosmasbio.mark1.data.local.Mark1Database/8.json").bufferedReader().use { it.readText() })
            .getJSONObject("database")
        val path = context.getDatabasePath(name).apply { parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indexes = entity.getJSONArray("indices")
                for (j in 0 until indexes.length()) old.execSQL(indexes.getJSONObject(j)
                    .getString("createSql").replace("\${TABLE_NAME}", table))
            }
            old.insertOrThrow("persons", null, ContentValues().apply {
                put("personId", "existing"); put("name", "Existing person"); put("dateOfBirth", "01/01/1990")
                put("email", "existing@example.com"); put("phoneNumber", "202-555-0100")
                put("organization", "Existing organization"); put("createdAt", 123L)
            })
            old.version = 8
        }
        val db = Room.databaseBuilder(context, Mark1Database::class.java, name)
            .addMigrations(Mark1Database.MIGRATION_8_9, Mark1Database.MIGRATION_9_10, Mark1Database.MIGRATION_10_11).build()
        try {
            val person = requireNotNull(db.personDao().findById("existing"))
            assertEquals("Existing person", person.name)
            assertEquals("existing@example.com", person.email)
            assertEquals(123L, person.createdAt)
            assertNull(person.registrationLocation)
            val location = RegistrationLocation("Seoul", 37.5665, 126.9780, null, 1795651200000)
            val repo = ExamRepository(db)
            repo.savePersonInfo(requireNotNull(repo.personInfo("existing")).copy(registrationLocation = location), "existing")
            assertEquals(location, repo.personInfo("existing")!!.registrationLocation)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
