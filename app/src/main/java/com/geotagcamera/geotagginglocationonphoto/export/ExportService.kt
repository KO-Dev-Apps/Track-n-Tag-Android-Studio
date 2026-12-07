package com.geotagcamera.geotagginglocationonphoto.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.geotagcamera.geotagginglocationonphoto.data.AppDatabase
import com.geotagcamera.geotagginglocationonphoto.data.TagEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackPointEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackSessionEntity
import com.geotagcamera.geotagginglocationonphoto.support.AppLog
import com.geotagcamera.geotagginglocationonphoto.util.FileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ExportService {
    private const val TAG = "ExportService"

    data class ExportResult(
        val kmlFile: File? = null,
        val gpxFile: File? = null,
        val csvFile: File? = null
    )

    suspend fun exportToKML(sessionId: Long, context: Context): File? = exportFormat(context, sessionId, "kml")
    suspend fun exportToGPX(sessionId: Long, context: Context): File? = exportFormat(context, sessionId, "gpx")
    suspend fun exportToCSV(sessionId: Long, context: Context): File? = exportFormat(context, sessionId, "csv")

    suspend fun exportFormat(context: Context, sessionId: Long, format: String): File? = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        val session = db.trackDao().getSessionById(sessionId) ?: return@withContext null
        val points = db.trackDao().getPointsForSession(sessionId)
        val tags = db.trackDao().getTagsForSession(sessionId)

        val baseExportsDir = FileHelper.getExportsDir(context)
        val safeName = session.name.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
        val sessionExportsDir = File(baseExportsDir, safeName)
        if (!sessionExportsDir.exists()) sessionExportsDir.mkdirs()

        val file = File(sessionExportsDir, "$safeName.$format")
        when (format.lowercase()) {
            "kml" -> writeKml(file, session, points, tags)
            "gpx" -> writeGpx(file, session, points, tags)
            "csv" -> writeCsv(file, session, points, tags)
            else -> return@withContext null
        }
        if (file.exists()) file else null
    }

    suspend fun exportTrackSession(context: Context, sessionId: Long): ExportResult = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        val session = db.trackDao().getSessionById(sessionId) ?: return@withContext ExportResult()
        val points = db.trackDao().getPointsForSession(sessionId)
        val tags = db.trackDao().getTagsForSession(sessionId)

        val baseExportsDir = FileHelper.getExportsDir(context)
        val safeName = session.name.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
        val sessionExportsDir = File(baseExportsDir, safeName)
        if (!sessionExportsDir.exists()) sessionExportsDir.mkdirs()

        val kmlFile = File(sessionExportsDir, "$safeName.kml")
        val gpxFile = File(sessionExportsDir, "$safeName.gpx")
        val csvFile = File(sessionExportsDir, "$safeName.csv")

        runCatching { writeKml(kmlFile, session, points, tags) }.onFailure { AppLog.w(TAG, "KML Export failed", it) }
        runCatching { writeGpx(gpxFile, session, points, tags) }.onFailure { AppLog.w(TAG, "GPX Export failed", it) }
        runCatching { writeCsv(csvFile, session, points, tags) }.onFailure { AppLog.w(TAG, "CSV Export failed", it) }

        ExportResult(
            kmlFile = if (kmlFile.exists()) kmlFile else null,
            gpxFile = if (gpxFile.exists()) gpxFile else null,
            csvFile = if (csvFile.exists()) csvFile else null
        )
    }

    fun shareFile(context: Context, file: File, mimeType: String = "*/*") {
        try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.exports",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Bagikan File Track & Tag")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (e: Exception) {
            AppLog.e(TAG, "Error sharing file: ${file.name}", e)
        }
    }

    private fun writeKml(file: File, session: TrackSessionEntity, points: List<TrackPointEntity>, tags: List<TagEntity>) {
        val newLine = "\r\n"
        file.bufferedWriter().use { writer ->
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + newLine)
            writer.write("<kml xmlns=\"http://www.opengis.net/kml/2.2\">" + newLine)
            writer.write(" <Document>" + newLine)
            writer.write("  <name>${escapeXml(session.name)}</name>" + newLine)
            writer.write("  <description><![CDATA[Session: ${session.name}, Points: ${points.size}, Tags: ${tags.size}]]></description>" + newLine)

            // Track style
            writer.write("  <Style id=\"TrackStyle\">" + newLine)
            writer.write("   <LineStyle><color>ff0000ff</color><width>4</width></LineStyle>" + newLine)
            writer.write("  </Style>" + newLine)

            // Tags (Placemarks)
            tags.forEachIndexed { index, tag ->
                val tagTitle = tag.namaTiang ?: "Tag #${index + 1}"
                val tagDesc = "Nama Tiang: ${tag.namaTiang ?: "-"}\nJenis: ${tag.jenisTiang ?: "-"}\nSegmen: ${tag.segmenTiang ?: "-"}\nKeterangan: ${tag.keterangan ?: "-"}\nPhoto: ${tag.photoPath}"
                writer.write("  <Placemark id=\"tag_${tag.id}\">" + newLine)
                writer.write("   <name>${escapeXml(tagTitle)}</name>" + newLine)
                writer.write("   <description><![CDATA[$tagDesc]]></description>" + newLine)
                writer.write("   <Point>" + newLine)
                writer.write("    <coordinates>${tag.longitude},${tag.latitude},${tag.altitudeMeters ?: 0.0}</coordinates>" + newLine)
                writer.write("   </Point>" + newLine)
                writer.write("  </Placemark>" + newLine)
            }

            // TrackLine
            if (points.isNotEmpty()) {
                writer.write("  <Placemark id=\"track_${session.id}\">" + newLine)
                writer.write("   <name>${escapeXml(session.name)}</name>" + newLine)
                writer.write("   <styleUrl>#TrackStyle</styleUrl>" + newLine)
                writer.write("   <LineString>" + newLine)
                writer.write("    <coordinates>" + newLine)
                points.forEach { pt ->
                    writer.write("     ${pt.longitude},${pt.latitude},${pt.altitudeMeters ?: 0.0}" + newLine)
                }
                writer.write("    </coordinates>" + newLine)
                writer.write("   </LineString>" + newLine)
                writer.write("  </Placemark>" + newLine)
            }

            writer.write(" </Document>" + newLine)
            writer.write("</kml>" + newLine)
        }
    }

    private fun writeGpx(file: File, session: TrackSessionEntity, points: List<TrackPointEntity>, tags: List<TagEntity>) {
        val newLine = "\r\n"
        val dfGpx = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        file.bufferedWriter().use { writer ->
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + newLine)
            writer.write("<gpx version=\"1.1\" creator=\"TrackAndTag\" xmlns=\"http://www.topografix.com/GPX/1/1\">" + newLine)
            writer.write(" <metadata>" + newLine)
            writer.write("  <name>${escapeXml(session.name)}</name>" + newLine)
            writer.write("  <time>${dfGpx.format(Date(session.startTimeEpochMs))}</time>" + newLine)
            writer.write(" </metadata>" + newLine)

            // Waypoints from Tags
            tags.forEachIndexed { index, tag ->
                val tagTitle = tag.namaTiang ?: "Tag #${index + 1}"
                val tagDesc = "Nama Tiang: ${tag.namaTiang ?: "-"}\nJenis: ${tag.jenisTiang ?: "-"}\nSegmen: ${tag.segmenTiang ?: "-"}\nKeterangan: ${tag.keterangan ?: "-"}"
                writer.write(" <wpt lat=\"${tag.latitude}\" lon=\"${tag.longitude}\">" + newLine)
                writer.write("  <ele>${tag.altitudeMeters ?: 0.0}</ele>" + newLine)
                writer.write("  <time>${dfGpx.format(Date(tag.timestampEpochMs))}</time>" + newLine)
                writer.write("  <name>${escapeXml(tagTitle)}</name>" + newLine)
                writer.write("  <desc>${escapeXml(tagDesc)}</desc>" + newLine)
                writer.write(" </wpt>" + newLine)
            }

            // Track Points
            if (points.isNotEmpty()) {
                writer.write(" <trk>" + newLine)
                writer.write("  <name>${escapeXml(session.name)}</name>" + newLine)
                writer.write("  <trkseg>" + newLine)
                points.forEach { pt ->
                    writer.write("   <trkpt lat=\"${pt.latitude}\" lon=\"${pt.longitude}\">" + newLine)
                    pt.altitudeMeters?.let { writer.write("    <ele>$it</ele>" + newLine) }
                    writer.write("    <time>${dfGpx.format(Date(pt.timestampEpochMs))}</time>" + newLine)
                    pt.speedMps?.let { writer.write("    <speed>$it</speed>" + newLine) }
                    writer.write("   </trkpt>" + newLine)
                }
                writer.write("  </trkseg>" + newLine)
                writer.write(" </trk>" + newLine)
            }

            writer.write("</gpx>" + newLine)
        }
    }

    private fun writeCsv(file: File, session: TrackSessionEntity, points: List<TrackPointEntity>, tags: List<TagEntity>) {
        val newLine = "\r\n"
        val dfCsv = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        file.bufferedWriter().use { writer ->
            writer.write("Type,Timestamp,Latitude,Longitude,Altitude(m),Accuracy(m),Nama_Tiang,Jenis_Tiang,Segmen_Tiang,Keterangan,Note_Or_Path" + newLine)

            tags.forEach { tag ->
                val timeStr = dfCsv.format(Date(tag.timestampEpochMs))
                val altStr = tag.altitudeMeters?.toString() ?: ""
                val accStr = tag.accuracyMeters?.toString() ?: ""
                val nama = (tag.namaTiang ?: "").replace(",", ";")
                val jenis = (tag.jenisTiang ?: "").replace(",", ";")
                val segmen = (tag.segmenTiang ?: "").replace(",", ";")
                val ket = (tag.keterangan ?: "").replace(",", ";")
                val noteStr = (tag.note ?: tag.photoPath).replace(",", ";")
                writer.write("TAG,$timeStr,${tag.latitude},${tag.longitude},$altStr,$accStr,$nama,$jenis,$segmen,$ket,$noteStr$newLine")
            }

            points.forEach { pt ->
                val timeStr = dfCsv.format(Date(pt.timestampEpochMs))
                val altStr = pt.altitudeMeters?.toString() ?: ""
                val accStr = pt.accuracyMeters?.toString() ?: ""
                val speedStr = pt.speedMps?.toString() ?: ""
                val bearingStr = pt.bearingDegrees?.toString() ?: ""
                writer.write("TRACK,$timeStr,${pt.latitude},${pt.longitude},$altStr,$accStr,,,,,$speedStr,$bearingStr,$newLine")
            }
        }
    }

    private fun escapeXml(str: String): String {
        return str.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
