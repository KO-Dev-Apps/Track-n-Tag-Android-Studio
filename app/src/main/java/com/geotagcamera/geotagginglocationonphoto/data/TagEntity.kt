package com.geotagcamera.geotagginglocationonphoto.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Entity representing a Tagged Photo taken at a specific GPS location.
 * Optionally linked to an active TrackSession via [sessionId].
 */
@Entity(
    tableName = "tags",
    indices = [Index("sessionId")]
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val sessionId: Long? = null,
    val photoPath: String,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null,
    val accuracyMeters: Float? = null,
    val timestampEpochMs: Long = System.currentTimeMillis(),
    val note: String? = null,
    val namaTiang: String? = null,
    val jenisTiang: String? = null,
    val segmenTiang: String? = null,
    val keterangan: String? = null
)
