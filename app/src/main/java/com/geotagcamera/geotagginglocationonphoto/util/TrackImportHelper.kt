package com.geotagcamera.geotagginglocationonphoto.util

import android.content.Context
import android.net.Uri
import com.geotagcamera.geotagginglocationonphoto.data.AppDatabase
import com.geotagcamera.geotagginglocationonphoto.data.TrackPointEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackSessionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object TrackImportHelper {

    suspend fun importFile(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val contentResolver = context.contentResolver
        val fileName = runCatching {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
            }
        }.getOrNull() ?: "Imported Track"

        val text = runCatching {
            contentResolver.openInputStream(uri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream)).use { it.readText() }
            }
        }.getOrNull() ?: return@withContext false

        val points = mutableListOf<TrackPointEntity>()
        val lower = text.lowercase()

        if (lower.contains("<gpx")) {
            parseGpx(text, points)
        } else if (lower.contains("<kml")) {
            parseKml(text, points)
        } else {
            return@withContext false
        }

        if (points.isEmpty()) return@withContext false

        val db = AppDatabase.get(context)
        val startTime = points.minOfOrNull { it.timestampEpochMs } ?: System.currentTimeMillis()
        val endTime = points.maxOfOrNull { it.timestampEpochMs } ?: startTime

        val session = TrackSessionEntity(
            name = fileName.substringBeforeLast('.'),
            description = "Imported track file",
            startTimeEpochMs = startTime,
            endTimeEpochMs = endTime,
            pointCount = points.size.toLong(),
            isImported = true,
            isRecording = false,
            minLat = points.minOfOrNull { it.latitude },
            maxLat = points.maxOfOrNull { it.latitude },
            minLon = points.minOfOrNull { it.longitude },
            maxLon = points.maxOfOrNull { it.longitude }
        )

        val sessionId = db.trackDao().insertSession(session)
        points.forEach { pt ->
            db.trackDao().insertPoint(pt.copy(sessionId = sessionId))
        }
        true
    }

    private fun parseGpx(text: String, points: MutableList<TrackPointEntity>) {
        val trkptRegex = "<trkpt\\s+lat=\"([^\"]+)\"\\s+lon=\"([^\"]+)\"[^>]*>(.*?)</trkpt>".toRegex(RegexOption.DOT_MATCHES_ALL)
        val eleRegex = "<ele>([^<]+)</ele>".toRegex()
        val timeRegex = "<time>([^<]+)</time>".toRegex()

        trkptRegex.findAll(text).forEach { match ->
            val lat = match.groupValues[1].toDoubleOrNull() ?: return@forEach
            val lon = match.groupValues[2].toDoubleOrNull() ?: return@forEach
            val inner = match.groupValues[3]
            val alt = eleRegex.find(inner)?.groupValues?.get(1)?.toDoubleOrNull()
            val timeStr = timeRegex.find(inner)?.groupValues?.get(1)
            val time = parseIsoTime(timeStr)

            points.add(
                TrackPointEntity(
                    sessionId = 0,
                    latitude = lat,
                    longitude = lon,
                    altitudeMeters = alt,
                    timestampEpochMs = time
                )
            )
        }
    }

    private fun parseKml(text: String, points: MutableList<TrackPointEntity>) {
        val coordRegex = "<coordinates>(.*?)</coordinates>".toRegex(RegexOption.DOT_MATCHES_ALL)
        coordRegex.findAll(text).forEach { match ->
            val coordText = match.groupValues[1]
            coordText.split("\\s+".toRegex()).forEach { token ->
                val parts = token.trim().split(',')
                if (parts.size >= 2) {
                    val lon = parts[0].toDoubleOrNull() ?: return@forEach
                    val lat = parts[1].toDoubleOrNull() ?: return@forEach
                    val alt = if (parts.size >= 3) parts[2].toDoubleOrNull() else null
                    points.add(
                        TrackPointEntity(
                            sessionId = 0,
                            latitude = lat,
                            longitude = lon,
                            altitudeMeters = alt,
                            timestampEpochMs = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    private fun parseIsoTime(timeStr: String?): Long {
        if (timeStr == null) return System.currentTimeMillis()
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(timeStr)?.time ?: System.currentTimeMillis()
        }.getOrDefault(System.currentTimeMillis())
    }
}
