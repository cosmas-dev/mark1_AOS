package com.cosmasbio.mark1.data.local

import com.cosmasbio.mark1.data.input.ReaderInput
import com.cosmasbio.mark1.data.input.ReaderInputChunk
import com.cosmasbio.mark1.data.input.ReaderInputDao
import com.cosmasbio.mark1.data.reading.LocalReadingDao
import com.cosmasbio.mark1.data.reading.LocalReadingRow
import com.cosmasbio.mark1.data.reading.LocalLaneRow
import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ReaderInput::class,
        ReaderInputChunk::class,
        LocalReadingRow::class,
        LocalLaneRow::class,
        AccountEntity::class,
        PersonEntity::class,
        CaptureEntity::class,
        AnalysisEntity::class,
        SerialCounterEntity::class,
    ],
    version = 11,
    exportSchema = true,
)
abstract class Mark1Database : RoomDatabase() {
    abstract fun localReadingDao(): LocalReadingDao
    abstract fun readerInputDao(): ReaderInputDao
    abstract fun accountDao(): AccountDao
    abstract fun personDao(): PersonDao
    abstract fun captureDao(): CaptureDao
    abstract fun analysisDao(): AnalysisDao
    abstract fun serialCounterDao(): SerialCounterDao

    companion object {
        @Volatile
        private var instance: Mark1Database? = null

        /**
         * v1 -> v2: 로그인 계정 테이블 추가.
         * 기존에 저장된 검사 데이터를 유지해야 하므로 destructive migration 대신
         * 테이블만 새로 만든다.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `accounts` (
                        `accountId` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `passwordHash` TEXT NOT NULL,
                        `passwordSalt` TEXT NOT NULL,
                        `passwordIterations` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `lastLoginAt` INTEGER,
                        PRIMARY KEY(`accountId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_accounts_email` " +
                        "ON `accounts` (`email`)"
                )
            }
        }

        /** v2 -> v3: 검사를 한 로그인 계정(ownerUserId) 컬럼 추가. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `ownerUserId` TEXT")
            }
        }

        /**
         * v3 -> v4: 전송 묶음 ID(uploadId)와 단계별 접수 상태, 서버 상태, 마지막 HTTP 코드 추가.
         * 이미 SYNCED 인 검사는 그대로 두고, 전송 중이던 검사는 새 컬럼 기본값(미접수)에서 이어서 보낸다.
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `uploadId` TEXT")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `personSynced` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `metaSynced` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `imageSynced` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `analysisSynced` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `serverStatus` TEXT")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `lastHttpStatus` INTEGER")
            }
        }

        /** v4 -> v5: 서버가 알려준 판독 상태(interpretationStatus)와 접수 영수증(receiptId) 추가. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `interpretationStatus` TEXT")
                db.execSQL("ALTER TABLE `captures` ADD COLUMN `receiptId` TEXT")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE captures ADD COLUMN resultStatus TEXT NOT NULL DEFAULT 'LEGACY'")
                listOf("resultError", "resultSerial", "resultIssuerId", "payloadCanonical", "payloadHash",
                    "resultImagePath", "resultSha256", "remoteResultImageKey").forEach {
                    db.execSQL("ALTER TABLE captures ADD COLUMN $it TEXT")
                }
                db.execSQL("ALTER TABLE captures ADD COLUMN resultSequence INTEGER")
                db.execSQL("ALTER TABLE captures ADD COLUMN resultImageSynced INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE UNIQUE INDEX index_captures_resultSerial ON captures(resultSerial)")
                db.execSQL("CREATE UNIQUE INDEX index_captures_resultIssuerId_resultSequence ON captures(resultIssuerId, resultSequence)")
                db.execSQL("CREATE TABLE IF NOT EXISTS serial_counter (issuerId TEXT NOT NULL PRIMARY KEY, lastSequence INTEGER NOT NULL)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE captures ADD COLUMN sourceImageSha256 TEXT")
                db.execSQL("ALTER TABLE captures ADD COLUMN imageRole TEXT NOT NULL DEFAULT 'ORIGINAL'")
                db.execSQL("ALTER TABLE captures ADD COLUMN sourceCleanupPath TEXT")
                // Preserve files and in-flight/received original uploads. Conversion is verified in code.
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE captures ADD COLUMN uploadSnapshot TEXT")
                // These older requests may already exist on the server. Their exact original bodies
                // cannot be reconstructed from editable rows. Preserve a marker even after UI requeue.
                db.execSQL("UPDATE captures SET uploadSnapshot = '' WHERE uploadId IS NOT NULL AND " +
                    "(personSynced = 1 OR metaSynced = 1 OR imageSynced = 1 OR resultImageSynced = 1 OR analysisSynced = 1 " +
                    "OR syncStatus IN ('UPLOADING', 'FAILED', 'ACTION_REQUIRED', 'REVIEW_RECEIVED', 'CONFLICT'))")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE persons ADD COLUMN registration_regionName TEXT")
                db.execSQL("ALTER TABLE persons ADD COLUMN registration_latitude REAL")
                db.execSQL("ALTER TABLE persons ADD COLUMN registration_longitude REAL")
                db.execSQL("ALTER TABLE persons ADD COLUMN registration_accuracyMeters REAL")
                db.execSQL("ALTER TABLE persons ADD COLUMN registration_capturedAt INTEGER")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE reader_inputs (
                    captureId TEXT NOT NULL PRIMARY KEY, kitKey TEXT NOT NULL, signedQr BLOB NOT NULL,
                    imageSha256 TEXT NOT NULL, imageFormat TEXT NOT NULL, width INTEGER NOT NULL,
                    height INTEGER NOT NULL, byteCount INTEGER NOT NULL, receivedAt INTEGER NOT NULL,
                    command TEXT NOT NULL, authenticity TEXT NOT NULL, quantitationHold TEXT NOT NULL,
                    personId TEXT, ownerUserId TEXT, readerModel TEXT NOT NULL)""")
                db.execSQL("CREATE UNIQUE INDEX index_reader_inputs_kitKey ON reader_inputs(kitKey)")
                db.execSQL("""CREATE TABLE reader_input_chunks (
                    captureId TEXT NOT NULL, part INTEGER NOT NULL, ciphertext BLOB NOT NULL,
                    PRIMARY KEY(captureId, part), FOREIGN KEY(captureId) REFERENCES reader_inputs(captureId)
                    ON UPDATE NO ACTION ON DELETE CASCADE)""")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reader_inputs ADD COLUMN examPlace BLOB")
                db.execSQL("""CREATE TABLE local_readings (
                    captureId TEXT NOT NULL, revision INTEGER NOT NULL, runKey TEXT NOT NULL,
                    envelope BLOB NOT NULL, transferState TEXT NOT NULL, PRIMARY KEY(captureId, revision),
                    FOREIGN KEY(captureId) REFERENCES reader_inputs(captureId) ON DELETE CASCADE)""")
                db.execSQL("CREATE UNIQUE INDEX index_local_readings_captureId_runKey ON local_readings(captureId, runKey)")
                db.execSQL("""CREATE TABLE local_reading_lanes (
                    captureId TEXT NOT NULL, revision INTEGER NOT NULL, slot INTEGER NOT NULL,
                    envelope BLOB NOT NULL, PRIMARY KEY(captureId, revision, slot),
                    FOREIGN KEY(captureId, revision) REFERENCES local_readings(captureId, revision) ON DELETE CASCADE)""")
            }
        }

        fun getInstance(context: Context): Mark1Database =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    Mark1Database::class.java,
                    "mark1.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
                    .build()
                    .also { instance = it }
            }
    }
}
