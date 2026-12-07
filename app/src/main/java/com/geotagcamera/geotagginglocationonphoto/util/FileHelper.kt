package com.geotagcamera.geotagginglocationonphoto.util

import android.content.Context
import android.os.Environment
import java.io.File

object FileHelper {
    private const val BASE_FOLDER = "TrackAndTag"

    fun getTracksDir(context: Context): File {
        val base = getBaseDir(context)
        val dir = File(base, "Tracks")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getPhotosDir(context: Context): File {
        val base = getBaseDir(context)
        val dir = File(base, "Photos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getCapturePhotosDir(context: Context): File {
        val base = getBaseDir(context)
        val dir = File(base, "Photos/Capture")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getTagsPhotosDir(context: Context, trackName: String): File {
        val base = getBaseDir(context)
        val safeName = trackName.trim().replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_').ifEmpty { "track" }
        val dir = File(base, "Photos/Tags/$safeName")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getExportsDir(context: Context): File {
        val base = getBaseDir(context)
        val dir = File(base, "Exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun getBaseDir(context: Context): File {
        val externalStorage = context.getExternalFilesDir(null)
            ?: context.filesDir
        val base = File(externalStorage, BASE_FOLDER)
        if (!base.exists()) base.mkdirs()
        return base
    }
}
