package com.geotagcamera.geotagginglocationonphoto.service

import android.content.Context
import android.net.Uri
import android.util.Log
import android.util.Xml
import com.geotagcamera.geotagginglocationonphoto.data.AppDatabase
import com.geotagcamera.geotagginglocationonphoto.data.TagEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackPointEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackSessionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.InputStreamReader

data class ImportResult(
    val success: Boolean,
    val fileName: String = "",
    val routeCount: Int = 0,
    val waypointCount: Int = 0
)

object ImportService {

    suspend fun importFile(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val contentResolver = context.contentResolver
        val fileName = runCatching {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
            }
        }.getOrNull() ?: "Imported Track"

        val inputStream = contentResolver.openInputStream(uri) ?: return@withContext ImportResult(false, fileName)
        val baseName = fileName.substringBeforeLast('.')

        val segments = mutableListOf<MutableList<TrackPointEntity>>()
        var currentSegment = mutableListOf<TrackPointEntity>()
        val importedTags = mutableListOf<TagEntity>()

        var segmentPointTime = System.currentTimeMillis()

        runCatching {
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(InputStreamReader(inputStream))
            }

            var eventType = parser.eventType
            var currentLat: Double? = null
            var currentLon: Double? = null
            var currentEle: Double? = null

            var insidePlacemark = false
            var insidePoint = false
            var insideWpt = false
            var insideLineString = false

            var placemarkName: String? = null
            var placemarkDesc: String? = null
            var placemarkLat: Double? = null
            var placemarkLon: Double? = null
            var placemarkAlt: Double? = null

            var accumulatedText = StringBuilder()

            while (eventType != XmlPullParser.END_DOCUMENT) {
                val rawTagName = parser.name
                val localName = rawTagName?.substringAfter(':') ?: ""

                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        accumulatedText = StringBuilder()
                        if (localName.equals("LineString", ignoreCase = true) ||
                            localName.equals("trkseg", ignoreCase = true) ||
                            localName.equals("Track", ignoreCase = true)
                        ) {
                            insideLineString = true
                            currentSegment = mutableListOf()
                        } else if (localName.equals("Point", ignoreCase = true)) {
                            insidePoint = true
                        } else if (localName.equals("Placemark", ignoreCase = true)) {
                            insidePlacemark = true
                            placemarkName = null
                            placemarkDesc = null
                            placemarkLat = null
                            placemarkLon = null
                            placemarkAlt = null
                        } else if (localName.equals("wpt", ignoreCase = true)) {
                            insideWpt = true
                            placemarkName = null
                            placemarkDesc = null
                            placemarkAlt = null
                            placemarkLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                            placemarkLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                        } else if (localName.equals("trkpt", ignoreCase = true)) {
                            currentLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                            currentLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (parser.text != null) {
                            accumulatedText.append(parser.text)
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val text = accumulatedText.toString().trim()
                        if (localName.equals("name", ignoreCase = true) && (insidePlacemark || insideWpt)) {
                            placemarkName = text
                        } else if ((localName.equals("description", ignoreCase = true) || localName.equals("desc", ignoreCase = true)) && (insidePlacemark || insideWpt)) {
                            placemarkDesc = text
                        } else if (localName.equals("ele", ignoreCase = true)) {
                            currentEle = text.toDoubleOrNull()
                            if (insideWpt || insidePlacemark) {
                                placemarkAlt = currentEle
                            }
                        } else if (localName.equals("trkpt", ignoreCase = true)) {
                            if (currentLat != null && currentLon != null) {
                                currentSegment.add(
                                    TrackPointEntity(
                                        sessionId = 0,
                                        latitude = currentLat,
                                        longitude = currentLon,
                                        altitudeMeters = currentEle,
                                        timestampEpochMs = segmentPointTime
                                    )
                                )
                                segmentPointTime += 1000L
                                currentLat = null
                                currentLon = null
                                currentEle = null
                            }
                        } else if (localName.equals("coord", ignoreCase = true)) {
                            val parts = text.split("\\s+".toRegex())
                            if (parts.size >= 2) {
                                val lon = parts[0].toDoubleOrNull()
                                val lat = parts[1].toDoubleOrNull()
                                val alt = if (parts.size >= 3) parts[2].toDoubleOrNull() else null
                                if (lat != null && lon != null) {
                                    currentSegment.add(
                                        TrackPointEntity(
                                            sessionId = 0,
                                            latitude = lat,
                                            longitude = lon,
                                            altitudeMeters = alt,
                                            timestampEpochMs = segmentPointTime
                                        )
                                    )
                                    segmentPointTime += 1000L
                                }
                            }
                        } else if (localName.equals("coordinates", ignoreCase = true)) {
                            if (insidePoint || (insidePlacemark && !insideLineString)) {
                                val token = text.split("\\s+".toRegex()).firstOrNull { it.isNotBlank() }
                                if (token != null) {
                                    val parts = token.split(',')
                                    if (parts.size >= 2) {
                                        placemarkLon = parts[0].toDoubleOrNull()
                                        placemarkLat = parts[1].toDoubleOrNull()
                                        if (parts.size >= 3) {
                                            placemarkAlt = parts[2].toDoubleOrNull()
                                        }
                                    }
                                }
                            } else {
                                text.split("\\s+".toRegex()).forEach { token ->
                                    val parts = token.trim().split(',')
                                    if (parts.size >= 2) {
                                        val lon = parts[0].toDoubleOrNull()
                                        val lat = parts[1].toDoubleOrNull()
                                        val alt = if (parts.size >= 3) parts[2].toDoubleOrNull() else null
                                        if (lat != null && lon != null) {
                                            currentSegment.add(
                                                TrackPointEntity(
                                                    sessionId = 0,
                                                    latitude = lat,
                                                    longitude = lon,
                                                    altitudeMeters = alt,
                                                    timestampEpochMs = segmentPointTime
                                                )
                                            )
                                            segmentPointTime += 1000L
                                        }
                                    }
                                }
                            }
                        } else if (localName.equals("LineString", ignoreCase = true) ||
                            localName.equals("trkseg", ignoreCase = true) ||
                            localName.equals("Track", ignoreCase = true)
                        ) {
                            if (currentSegment.isNotEmpty()) {
                                segments.add(currentSegment)
                                currentSegment = mutableListOf()
                            }
                            insideLineString = false
                        } else if (localName.equals("Point", ignoreCase = true)) {
                            insidePoint = false
                        } else if (localName.equals("Placemark", ignoreCase = true)) {
                            if (placemarkLat != null && placemarkLon != null) {
                                importedTags.add(
                                    TagEntity(
                                        sessionId = 0,
                                        photoPath = "",
                                        latitude = placemarkLat,
                                        longitude = placemarkLon,
                                        altitudeMeters = placemarkAlt,
                                        namaTiang = placemarkName ?: "Placemark",
                                        keterangan = placemarkDesc
                                    )
                                )
                            }
                            insidePlacemark = false
                        } else if (localName.equals("wpt", ignoreCase = true)) {
                            if (placemarkLat != null && placemarkLon != null) {
                                importedTags.add(
                                    TagEntity(
                                        sessionId = 0,
                                        photoPath = "",
                                        latitude = placemarkLat,
                                        longitude = placemarkLon,
                                        altitudeMeters = placemarkAlt,
                                        namaTiang = placemarkName ?: "Waypoint",
                                        keterangan = placemarkDesc
                                    )
                                )
                            }
                            insideWpt = false
                        }
                    }
                }
                eventType = parser.next()
            }

            if (segments.isEmpty() && currentSegment.isNotEmpty()) {
                segments.add(currentSegment)
            }
        }.onFailure { it.printStackTrace() }
        inputStream.close()

        if (segments.isEmpty() && importedTags.isEmpty()) return@withContext ImportResult(false, fileName)

        val db = AppDatabase.get(context)
        val startTime = System.currentTimeMillis()

        var totalPointsSaved = 0

        if (segments.isNotEmpty()) {
            val totalSegments = segments.size
            var firstSessionId: Long? = null

            segments.forEachIndexed { index, points ->
                if (points.isEmpty()) return@forEachIndexed

                val sessionName = if (totalSegments > 1) {
                    "Impor - ${baseName}_Bagian${index + 1}"
                } else {
                    "Impor - $baseName"
                }

                val session = TrackSessionEntity(
                    name = sessionName,
                    description = "Imported track file",
                    startTimeEpochMs = startTime + index,
                    pointCount = points.size.toLong(),
                    tagCount = if (index == 0) importedTags.size.toLong() else 0L,
                    isImported = true,
                    isRecording = false,
                    minLat = points.minOfOrNull { it.latitude },
                    maxLat = points.maxOfOrNull { it.latitude },
                    minLon = points.minOfOrNull { it.longitude },
                    maxLon = points.maxOfOrNull { it.longitude }
                )

                val newSessionId = db.trackDao().insertSession(session)
                if (firstSessionId == null) firstSessionId = newSessionId

                var countInSegment = 0
                points.forEach { pt ->
                    db.trackDao().insertPoint(pt.copy(sessionId = newSessionId))
                    countInSegment++
                }
                totalPointsSaved += countInSegment
                Log.d("ImportDebug", "Jumlah titik tersimpan: $countInSegment untuk session $newSessionId ($sessionName)")
            }

            val targetSessionId = firstSessionId ?: return@withContext ImportResult(true, fileName, segments.size, importedTags.size)
            importedTags.forEach { tag ->
                db.trackDao().insertTag(tag.copy(sessionId = targetSessionId))
            }
        } else {
            val session = TrackSessionEntity(
                name = "Impor - $baseName",
                description = "Imported waypoints file",
                startTimeEpochMs = startTime,
                pointCount = 0L,
                tagCount = importedTags.size.toLong(),
                isImported = true,
                isRecording = false,
                minLat = importedTags.minOfOrNull { it.latitude },
                maxLat = importedTags.maxOfOrNull { it.latitude },
                minLon = importedTags.minOfOrNull { it.longitude },
                maxLon = importedTags.maxOfOrNull { it.longitude }
            )
            val newSessionId = db.trackDao().insertSession(session)
            importedTags.forEach { tag ->
                db.trackDao().insertTag(tag.copy(sessionId = newSessionId))
            }
            Log.d("ImportDebug", "Jumlah titik tersimpan: 0 (Waypoint Only) untuk session $newSessionId")
        }

        Log.d("ImportDebug", "Jumlah titik tersimpan total: $totalPointsSaved dari file $fileName")

        ImportResult(
            success = true,
            fileName = fileName,
            routeCount = segments.size,
            waypointCount = importedTags.size
        )
    }
}
