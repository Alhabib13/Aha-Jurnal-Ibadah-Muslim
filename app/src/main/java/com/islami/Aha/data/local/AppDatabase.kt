package com.islami.Aha.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.islami.Aha.data.model.HabitCompletionRecord
import com.islami.Aha.data.model.Habit
import com.islami.Aha.data.model.HadithContentEntity
import com.islami.Aha.data.model.SurahVerseEntity
import com.islami.Aha.data.model.UserHabitEntity
import com.islami.Aha.data.model.DeletedSyncRecord
import com.islami.Aha.data.model.ResearchLogEntity
import com.islami.Aha.data.model.DzikirHabitEntity

@Database(
    entities = [
        Habit::class,
        UserHabitEntity::class,
        HabitCompletionRecord::class,
        HadithContentEntity::class,
        SurahVerseEntity::class,
        DeletedSyncRecord::class,
        ResearchLogEntity::class,
        DzikirHabitEntity::class
    ],
    version = 20,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun habitDao(): HabitDao
    abstract fun userHabitDao(): UserHabitDao
    abstract fun habitCompletionDao(): HabitCompletionDao
    abstract fun dailyIslamicContentDao(): DailyIslamicContentDao
    abstract fun deletedSyncDao(): DeletedSyncDao
    abstract fun researchLogDao(): ResearchLogDao
    abstract fun dzikirHabitDao(): DzikirHabitDao

    companion object {
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_habits ADD COLUMN rakaat INTEGER")
                db.execSQL("ALTER TABLE user_habits ADD COLUMN completedDateKey TEXT")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS habit_completion_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        habitKey TEXT NOT NULL,
                        dateKey TEXT NOT NULL,
                        category TEXT NOT NULL,
                        source TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_habit_completion_records_habitKey_dateKey ON habit_completion_records(habitKey, dateKey)"
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!columnExists(db, "user_habits", "rakaat")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN rakaat INTEGER")
                }
                if (!columnExists(db, "user_habits", "completedDateKey")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN completedDateKey TEXT")
                }
            }
        }

        // Rescue migration for devices that already ended up on schema version 8
        // without the two new columns due to previous inconsistent state.
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!columnExists(db, "user_habits", "rakaat")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN rakaat INTEGER")
                }
                if (!columnExists(db, "user_habits", "completedDateKey")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN completedDateKey TEXT")
                }
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Rescue inconsistent v9 states where these columns may still be missing.
                if (!columnExists(db, "user_habits", "rakaat")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN rakaat INTEGER")
                }
                if (!columnExists(db, "user_habits", "completedDateKey")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN completedDateKey TEXT")
                }

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS hadith_contents (
                        id TEXT NOT NULL,
                        text TEXT NOT NULL,
                        source TEXT NOT NULL,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS surah_verses (
                        id TEXT NOT NULL,
                        surahName TEXT NOT NULL,
                        ayahNumber INTEGER NOT NULL,
                        translation TEXT NOT NULL,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!columnExists(db, "user_habits", "updatedAt")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
                }
                if (!columnExists(db, "user_habits", "lastSyncedAt")) {
                    db.execSQL("ALTER TABLE user_habits ADD COLUMN lastSyncedAt INTEGER NOT NULL DEFAULT 0")
                }
                db.execSQL(
                    """
                    UPDATE user_habits
                    SET updatedAt = CASE
                        WHEN createdAt > 0 THEN createdAt
                        ELSE CAST(strftime('%s','now') AS INTEGER) * 1000
                    END
                    WHERE updatedAt = 0
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                if (!columnExists(db, "habit_completion_records", "isSynced")) {
                    db.execSQL(
                        "ALTER TABLE habit_completion_records ADD COLUMN isSynced INTEGER NOT NULL DEFAULT 0"
                    )
                }
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS deleted_sync_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        recordId TEXT NOT NULL,
                        recordType TEXT NOT NULL,
                        deletedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * v14: tabel antrean log penelitian. HANYA membuat tabel & indeks baru;
         * tidak ada ALTER/UPDATE/DELETE pada tabel yang sudah berisi data pengguna.
         * Kolom tanpa DEFAULT agar sama persis dengan skema entity (validasi Room).
         */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS research_logs (
                        slotKey TEXT NOT NULL,
                        tanggal TEXT NOT NULL,
                        jenisIbadah TEXT NOT NULL,
                        namaDetail TEXT,
                        namaDetailAsli TEXT,
                        status TEXT NOT NULL,
                        jumlah INTEGER,
                        jilid INTEGER,
                        jamPencatatan INTEGER,
                        sumberPencatatan TEXT,
                        ownerUid TEXT,
                        isSynced INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        jumlahAyat INTEGER,
                        juz INTEGER,
                        offsetWaktu TEXT NOT NULL,
                        selisihMenitDariAdzan INTEGER,
                        PRIMARY KEY(slotKey)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_research_logs_tanggal ON research_logs(tanggal)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_research_logs_isSynced ON research_logs(isSynced)")
            }
        }

        /**
         * v15: kolom dzikir di research_logs. HANYA ALTER TABLE ADD COLUMN (semua nullable);
         * baris lama tetap utuh dengan nilai NULL. habit_completion_records tidak disentuh.
         */
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_logs ADD COLUMN modePencatatan TEXT")
                db.execSQL("ALTER TABLE research_logs ADD COLUMN waktuDzikir TEXT")
                db.execSQL("ALTER TABLE research_logs ADD COLUMN targetHitungan INTEGER")
                db.execSQL("ALTER TABLE research_logs ADD COLUMN durasiDetik INTEGER")
            }
        }

        // Habit dzikir (konfigurasi pilihan pengguna). Tabel baru, tidak menyentuh tabel lain.
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS dzikir_habits (
                        id TEXT NOT NULL PRIMARY KEY,
                        slug TEXT NOT NULL,
                        namaDetailAsli TEXT,
                        modePencatatan TEXT NOT NULL,
                        waktuDzikir TEXT NOT NULL,
                        targetHitungan INTEGER,
                        createdAt INTEGER NOT NULL,
                        ownerUid TEXT
                    )
                    """.trimIndent()
                )
            }
        }

        /** v17: penanda jadwal_tidak_tersedia (A3). HANYA ADD COLUMN nullable; baris lama tetap NULL. */
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_logs ADD COLUMN jadwalTidakTersedia INTEGER")
            }
        }

        /**
         * v18 (Paket 1): keterangan_waktu, alasan_tertinggal, cara_sholat, terkait_sholat.
         * HANYA ADD COLUMN nullable; baris lama tetap NULL (= tidak diketahui).
         */
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_logs ADD COLUMN keteranganWaktu TEXT")
                db.execSQL("ALTER TABLE research_logs ADD COLUMN alasanTertinggal TEXT")
                db.execSQL("ALTER TABLE research_logs ADD COLUMN caraSholat TEXT")
                db.execSQL("ALTER TABLE research_logs ADD COLUMN terkaitSholat TEXT")
            }
        }

        /** v19 (Paket 2): kasus_batas_cuti. HANYA ADD COLUMN nullable; baris lama tetap NULL. */
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_logs ADD COLUMN kasusBatasCuti TEXT")
            }
        }

        /** v20: jam_adzan pada udzur Mode Cuti. HANYA ADD COLUMN nullable; baris lama tetap NULL. */
        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE research_logs ADD COLUMN jamAdzan INTEGER")
            }
        }

        private fun columnExists(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String
        ): Boolean {
            db.query("PRAGMA table_info($tableName)").use { cursor ->
                val nameIndex = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIndex >= 0 && cursor.getString(nameIndex) == columnName) {
                        return true
                    }
                }
            }
            return false
        }
    }
}
