package com.geotagcamera.geotagginglocationonphoto.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: TrackSessionEntity): Long

    @Update
    suspend fun updateSession(session: TrackSessionEntity)

    @Query("SELECT * FROM track_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: Long): TrackSessionEntity?

    @Query("SELECT * FROM track_sessions WHERE isRecording = 1 ORDER BY id DESC LIMIT 1")
    suspend fun getActiveSession(): TrackSessionEntity?

    @Query("SELECT * FROM track_sessions ORDER BY startTimeEpochMs DESC")
    fun getAllSessionsFlow(): Flow<List<TrackSessionEntity>>

    @Query("DELETE FROM track_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM track_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoint(point: TrackPointEntity): Long

    @Query("SELECT * FROM track_points WHERE sessionId = :sessionId ORDER BY timestampEpochMs ASC")
    suspend fun getPointsForSession(sessionId: Long): List<TrackPointEntity>

    @Query("SELECT * FROM track_points WHERE sessionId = :sessionId ORDER BY timestampEpochMs ASC")
    fun getPointsForSessionFlow(sessionId: Long): Flow<List<TrackPointEntity>>

    @Query("DELETE FROM track_points WHERE sessionId = :sessionId")
    suspend fun deletePointsForSession(sessionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTag(tag: TagEntity): Long

    @Update
    suspend fun updateTag(tag: TagEntity)

    @Delete
    suspend fun deleteTag(tag: TagEntity)

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteTagById(tagId: Long)

    @Query("SELECT COUNT(*) FROM tags WHERE sessionId = :sessionId")
    fun getTagCountFlow(sessionId: Long): Flow<Int>

    @Query("SELECT * FROM tags WHERE sessionId = :sessionId ORDER BY timestampEpochMs ASC")
    suspend fun getTagsForSession(sessionId: Long): List<TagEntity>

    @Query("SELECT * FROM tags WHERE sessionId = :sessionId ORDER BY timestampEpochMs ASC")
    fun getTagsForSessionFlow(sessionId: Long): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags ORDER BY timestampEpochMs DESC")
    fun getAllTagsFlow(): Flow<List<TagEntity>>
}
