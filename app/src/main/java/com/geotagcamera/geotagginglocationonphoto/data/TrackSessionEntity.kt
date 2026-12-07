package com.geotagcamera.geotagginglocationonphoto.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entity representing a GPS tracking session (Track).
 */
@Entity(tableName = "track_sessions")
data class TrackSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String = "",
    val description: String = "",
    val startTimeEpochMs: Long = System.currentTimeMillis(),
    val endTimeEpochMs: Long? = null,
    val totalDistanceMeters: Float = 0f,
    val movingDurationMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val maxSpeedMps: Float = 0f,
    val avgSpeedMps: Float = 0f,
    val avgMovingSpeedMps: Float = 0f,
    val altitudeUpMeters: Double = 0.0,
    val altitudeDownMeters: Double = 0.0,
    val minLat: Double? = null,
    val minLon: Double? = null,
    val maxLat: Double? = null,
    val maxLon: Double? = null,
    val pointCount: Long = 0L,
    val tagCount: Long = 0L,
    val trackType: Int = 0,
    val isRecording: Boolean = false,
    val isImported: Boolean = false
)
