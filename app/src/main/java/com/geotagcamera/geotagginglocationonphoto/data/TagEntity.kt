package com.geotagcamera.geotagginglocationonphoto.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Entity representing a Tagged Photo taken at a specific GPS location.
 * Linked to an active TrackSession via [sessionId] with CASCADE delete.
 */
@Entity(
    tableName = "tags",
    foreignKeys = [
        ForeignKey(
            entity = TrackSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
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
    val keterangan: String? = null,
    val markerColor: String? = null
)
