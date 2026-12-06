package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [MeasurementSession::class, GpsLogPoint::class, AnomalySatelliteSnapshot::class],
    version = 6,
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

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN rawFusedTimeDiffMs INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN rawFusedDiffTimeAlignedMeters REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN gnssStatusAgeMs INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN multipathUnknownCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN multipathNotDetectedCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN clockBiasUncNs REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN clockDriftUncNsps REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN adrCycleSlipCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN adrResetCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN prRateUncAvgMps REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN svTimeUncAvgNs REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN lowElevUsedCount INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN gstRmsMeters REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN gstLatErrMeters REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN gstLonErrMeters REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN gstAltErrMeters REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN isCharging INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN batteryTempC REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN screenOn INTEGER")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN accelStd REAL")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN anomalyFlag TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN eventTag TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `anomaly_satellite_snapshots` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sessionId` INTEGER NOT NULL,
                        `mainIndex` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `constellation` TEXT NOT NULL,
                        `svid` INTEGER NOT NULL,
                        `carrierFreqMhz` REAL,
                        `elevDeg` REAL,
                        `azimDeg` REAL,
                        `cn0DbHz` REAL,
                        `usedInFix` INTEGER,
                        `multipathIndicator` INTEGER,
                        `adrState` INTEGER,
                        `prRateUncMps` REAL,
                        `svTimeUncNs` INTEGER,
                        FOREIGN KEY(`sessionId`) REFERENCES `measurement_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_anomaly_satellite_snapshots_sessionId` ON `anomaly_satellite_snapshots` (`sessionId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_anomaly_satellite_snapshots_timestamp` ON `anomaly_satellite_snapshots` (`timestamp`)"
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gps_log_points ADD COLUMN googleLocationAccuracyOn INTEGER")
            }
        }

        fun getInstance(context: Context): GpsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    GpsDatabase::class.java,
                    "gps_precision_logger.db"
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6
                    )
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
