package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GpsDao {
    @Query("SELECT * FROM measurement_sessions ORDER BY startedAt DESC")
    fun observeAllSessions(): Flow<List<MeasurementSession>>

    @Query("SELECT * FROM measurement_sessions WHERE id = :sessionId")
    fun observeSession(sessionId: Long): Flow<MeasurementSession?>

    @Query("SELECT * FROM measurement_sessions WHERE id = :sessionId")
    suspend fun getSessionById(sessionId: Long): MeasurementSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: MeasurementSession): Long

    @Update
    suspend fun updateSession(session: MeasurementSession)

    @Query("UPDATE measurement_sessions SET title = :title, notes = :notes WHERE id = :sessionId")
    suspend fun updateSessionMetadata(sessionId: Long, title: String, notes: String)

    @Query("DELETE FROM measurement_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(point: GpsLogPoint): Long

    @Query("SELECT * FROM gps_log_points WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observePointsForSession(sessionId: Long): Flow<List<GpsLogPoint>>

    @Query("SELECT * FROM gps_log_points WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getPointsForSession(sessionId: Long): List<GpsLogPoint>
}
