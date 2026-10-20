package com.cosmasbio.mark1.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        AccountEntity::class,
        PersonEntity::class,
        CaptureEntity::class,
        AnalysisEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class Mark1Database : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun personDao(): PersonDao
    abstract fun captureDao(): CaptureDao
    abstract fun analysisDao(): AnalysisDao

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

        fun getInstance(context: Context): Mark1Database =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    Mark1Database::class.java,
                    "mark1.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { instance = it }
            }
    }
}
