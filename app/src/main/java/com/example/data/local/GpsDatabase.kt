package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MeasurementSession::class, GpsLogPoint::class],
    version = 4,
    exportSchema = false
)
abstract class GpsDatabase : RoomDatabase() {
    abstract fun gpsDao(): GpsDao

    companion object {
        @Volatile
        private var INSTANCE: GpsDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE measurement_sessions ADD COLUMN avgCn0DbHz REAL")
                db.execSQL("ALTER TABLE measurement_sessions ADD COLUMN avgHdop REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN maxCn0DbHz REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN hdop REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN vdop REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN pdop REAL")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN rawGpsAccuracyMeters REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN fusedAccuracyMeters REAL")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN l1Used INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN l5Used INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN l5AvgCn0DbHz REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN gpsUsed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN qzssUsed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN glonassUsed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN galileoUsed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN beidouUsed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN nmeaFixQuality INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN nmeaFixMode INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN multipathDetectedCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN adrValidCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN hwClockDiscontinuityCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN fusedLatitude REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN fusedLongitude REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN rawFusedDiffMeters REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN rawFixAgeMs INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN fusedFixAgeMs INTEGER")
            }
        }

        fun getInstance(context: Context): GpsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GpsDatabase::class.java,
                    "gps_precision_logger.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
