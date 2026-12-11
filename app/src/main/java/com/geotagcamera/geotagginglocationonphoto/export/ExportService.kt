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
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExportService {
    private const val TAG = "ExportService"

    data class ExportResult(
        val kmzFile: File? = null,
        val kmlFile: File? = null
    )

    suspend fun exportToKMZ(sessionId: Long, context: Context): File? = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        val session = db.trackDao().getSessionById(sessionId) ?: return@withContext null
        val points = db.trackDao().getPointsForSession(sessionId)
        val tags = db.trackDao().getTagsForSession(sessionId)

        val exportsDir = FileHelper.getExportsDir(context)
        val safeName = session.name.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
        val kmzFile = File(exportsDir, "$safeName.kmz")

        runCatching {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(kmzFile))).use { zos ->
                // Write doc.kml entry
                zos.putNextEntry(ZipEntry("doc.kml"))
                val kmlContent = buildKmlString(session, points, tags)
                zos.write(kmlContent.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                // Write images folder entries
                tags.forEach { tag ->
                    if (tag.photoPath.isNotBlank()) {
                        val imgFile = File(tag.photoPath)
                        if (imgFile.exists() && imgFile.isFile) {
                            val entryName = "images/${imgFile.name}"
                            zos.putNextEntry(ZipEntry(entryName))
                            FileInputStream(imgFile).use { fis ->
                                fis.copyTo(zos)
                            }
                            zos.closeEntry()
                        }
                    }
                }
            }
        }.onFailure { AppLog.e(TAG, "KMZ Export failed", it) }

        if (kmzFile.exists() && kmzFile.length() > 0) kmzFile else null
    }

    suspend fun exportToKML(sessionId: Long, context: Context): File? = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        val session = db.trackDao().getSessionById(sessionId) ?: return@withContext null
        val points = db.trackDao().getPointsForSession(sessionId)
        val tags = db.trackDao().getTagsForSession(sessionId)

        val exportsDir = FileHelper.getExportsDir(context)
        val safeName = session.name.replace("[^a-zA-Z0-9_-]".toRegex(), "_")
        val kmlFile = File(exportsDir, "$safeName.kml")

        runCatching {
            kmlFile.writeText(buildKmlString(session, points, tags), Charsets.UTF_8)
        }.onFailure { AppLog.e(TAG, "KML Export failed", it) }

        if (kmlFile.exists() && kmlFile.length() > 0) kmlFile else null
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

    private fun buildKmlString(
        session: TrackSessionEntity,
        points: List<TrackPointEntity>,
        tags: List<TagEntity>
    ): String {
        val newLine = "\r\n"
        val sb = StringBuilder()

        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>").append(newLine)
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">").append(newLine)
        sb.append(" <Document>").append(newLine)
        sb.append("  <name>${escapeXml(session.name)}</name>").append(newLine)
        sb.append("  <description><![CDATA[Session: ${session.name}, Points: ${points.size}, Tags: ${tags.size}]]></description>").append(newLine)

        // Track style
        sb.append("  <Style id=\"TrackStyle\">").append(newLine)
        sb.append("   <LineStyle><color>ff0000ff</color><width>4</width></LineStyle>").append(newLine)
        sb.append("  </Style>").append(newLine)

        // Generate <Style> with <IconStyle> for each unique tag color in ABGR format
        val uniqueColors = tags.map { tag ->
            val c = if (!tag.markerColor.isNullOrBlank()) {
                tag.markerColor
            } else if (tag.photoPath.isBlank()) {
                "#757575"
            } else {
                "#FF5722"
            }
            c.trim().removePrefix("#").lowercase(Locale.US)
        }.distinct()

        uniqueColors.forEach { cleanHex ->
            val styleId = "style_$cleanHex"
            val abgr = htmlHexToKmlAbgr("#$cleanHex")
            sb.append("  <Style id=\"$styleId\">").append(newLine)
            sb.append("   <IconStyle>").append(newLine)
            sb.append("    <color>$abgr</color>").append(newLine)
            sb.append("    <scale>1.1</scale>").append(newLine)
            sb.append("    <Icon><href>http://maps.google.com/mapfiles/kml/pushpin/wht-pushpin.png</href></Icon>").append(newLine)
            sb.append("   </IconStyle>").append(newLine)
            sb.append("  </Style>").append(newLine)
        }

        // Tags (Placemarks with custom IconStyle color reference and HTML description)
        tags.forEachIndexed { index, tag ->
            val tagTitle = tag.namaTiang ?: "Tag #${index + 1}"
            val rawColorHex = if (!tag.markerColor.isNullOrBlank()) {
                tag.markerColor
            } else if (tag.photoPath.isBlank()) {
                "#757575"
            } else {
                "#FF5722"
            }
            val cleanHex = rawColorHex.trim().removePrefix("#").lowercase(Locale.US)
            val styleId = "style_$cleanHex"

            val imgFile = if (tag.photoPath.isNotBlank()) File(tag.photoPath) else null
            val imgHtml = if (imgFile != null && imgFile.exists()) {
                "<br/><img src=\"images/${escapeXml(imgFile.name)}\" width=\"300\" />"
            } else ""

            val tagDescHtml = "<h3>${escapeXml(tagTitle)}</h3>" +
                    "<p><b>Nama Tiang:</b> ${escapeXml(tag.namaTiang ?: "-")}<br/>" +
                    "<b>Jenis:</b> ${escapeXml(tag.jenisTiang ?: "-")}<br/>" +
                    "<b>Segmen:</b> ${escapeXml(tag.segmenTiang ?: "-")}<br/>" +
                    "<b>Keterangan:</b> ${escapeXml(tag.keterangan ?: "-")}</p>" +
                    imgHtml

            sb.append("  <Placemark id=\"tag_${tag.id}\">").append(newLine)
            sb.append("   <name>${escapeXml(tagTitle)}</name>").append(newLine)
            sb.append("   <styleUrl>#$styleId</styleUrl>").append(newLine)
            sb.append("   <description><![CDATA[$tagDescHtml]]></description>").append(newLine)
            sb.append("   <Point>").append(newLine)
            sb.append("    <coordinates>${tag.longitude},${tag.latitude},${tag.altitudeMeters ?: 0.0}</coordinates>").append(newLine)
            sb.append("   </Point>").append(newLine)
            sb.append("  </Placemark>").append(newLine)
        }

        // TrackLine
        if (points.isNotEmpty()) {
            sb.append("  <Placemark id=\"track_${session.id}\">").append(newLine)
            sb.append("   <name>${escapeXml(session.name)}</name>").append(newLine)
            sb.append("   <styleUrl>#TrackStyle</styleUrl>").append(newLine)
            sb.append("   <LineString>").append(newLine)
            sb.append("    <coordinates>").append(newLine)
            points.forEach { pt ->
                sb.append("     ${pt.longitude},${pt.latitude},${pt.altitudeMeters ?: 0.0}").append(newLine)
            }
            sb.append("    </coordinates>").append(newLine)
            sb.append("   </LineString>").append(newLine)
            sb.append("  </Placemark>").append(newLine)
        }

        sb.append(" </Document>").append(newLine)
        sb.append("</kml>").append(newLine)

        return sb.toString()
    }

    private fun htmlHexToKmlAbgr(htmlHex: String): String {
        val clean = htmlHex.trim().removePrefix("#")
        return try {
            val colorInt = if (clean.length == 6) {
                android.graphics.Color.parseColor("#$clean")
            } else if (clean.length == 8) {
                android.graphics.Color.parseColor("#$clean")
            } else {
                android.graphics.Color.parseColor("#FF5722")
            }
            val alpha = android.graphics.Color.alpha(colorInt)
            val red = android.graphics.Color.red(colorInt)
            val green = android.graphics.Color.green(colorInt)
            val blue = android.graphics.Color.blue(colorInt)
            String.format(Locale.US, "%02x%02x%02x%02x", alpha, blue, green, red)
        } catch (e: Exception) {
            "ff2257ff"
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
