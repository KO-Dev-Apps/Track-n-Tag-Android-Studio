package com.geotagcamera.geotagginglocationonphoto.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.geotagcamera.geotagginglocationonphoto.MainActivity
import com.geotagcamera.geotagginglocationonphoto.R
import com.geotagcamera.geotagginglocationonphoto.data.AppDatabase
import com.geotagcamera.geotagginglocationonphoto.data.TrackPointEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackSessionEntity
import com.geotagcamera.geotagginglocationonphoto.location.LocationFix
import com.geotagcamera.geotagginglocationonphoto.location.LocationProvider
import com.geotagcamera.geotagginglocationonphoto.support.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Foreground Service for recording GPS Tracks and Tag points in Track & Tag.
 * Replaces GPSService.java and integrates Room DB, Coroutines/Flow, and Fused/Platform Location.
 */
class TrackingService : Service() {

    data class TrackingState(
        val isRecording: Boolean = false,
        val sessionId: Long? = null,
        val sessionName: String = "",
        val distanceMeters: Float = 0f,
        val durationMs: Long = 0L,
        val movingDurationMs: Long = 0L,
        val currentSpeedMps: Float = 0f,
        val maxSpeedMps: Float = 0f,
        val avgSpeedMps: Float = 0f,
        val altitudeUpMeters: Double = 0.0,
        val altitudeDownMeters: Double = 0.0,
        val pointCount: Long = 0L,
        val tagCount: Long = 0L,
        val lastFix: LocationFix? = null
    )

    inner class LocalBinder : Binder() {
        fun getService(): TrackingService = this@TrackingService
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var locationJob: Job? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private lateinit var notificationManager: NotificationManager
    private lateinit var db: AppDatabase

    private val _trackingState = MutableStateFlow(TrackingState())
    val trackingState: StateFlow<TrackingState> = _trackingState.asStateFlow()

    // Active session tracking variables (translated & adapted from Track.java)
    private var currentSessionId: Long? = null
    private var currentSessionName: String = ""
    private var startTimeMs: Long = 0L
    private var lastFixTimeMs: Long = 0L
    private var endTimeMs: Long = 0L

    private var lastSavedLat: Double = NOT_AVAILABLE
    private var lastSavedLon: Double = NOT_AVAILABLE
    private var lastSavedTimeMs: Long = 0L

    private var totalDistance: Float = 0f
    private var distanceInProgress: Float = 0f
    private var distanceLastAltitude: Long = NOT_AVAILABLE_LONG

    private var durationMs: Long = 0L
    private var movingDurationMs: Long = 0L

    private var latitudeStart: Double = NOT_AVAILABLE
    private var longitudeStart: Double = NOT_AVAILABLE
    private var altitudeStart: Double = NOT_AVAILABLE

    private var latitudeEnd: Double = NOT_AVAILABLE
    private var longitudeEnd: Double = NOT_AVAILABLE
    private var altitudeEnd: Double = NOT_AVAILABLE

    private var latitudeLastStepDistance: Double = NOT_AVAILABLE
    private var longitudeLastStepDistance: Double = NOT_AVAILABLE
    private var accuracyLastStepDistance: Float = STANDARD_ACCURACY

    private var altitudeLastStepAltitude: Double = NOT_AVAILABLE
    private var accuracyLastStepAltitude: Float = STANDARD_ACCURACY
    private var altitudeInProgress: Double = 0.0

    private var altitudeUp: Double = 0.0
    private var altitudeDown: Double = 0.0

    private var minLat: Double? = null
    private var minLon: Double? = null
    private var maxLat: Double? = null
    private var maxLon: Double? = null

    private var maxSpeed: Float = 0f
    private var pointCount: Long = 0L
    private var tagCount: Long = 0L

    private val altitudeFilter = SpikesChecker(12.0, 4L)
    private var oldNotificationText = ""

    override fun onCreate() {
        super.onCreate()
        db = AppDatabase.get(applicationContext)
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()

        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TrackAndTag:WakeLock")
        AppLog.i(TAG, "TrackingService created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_TRACKING -> {
                val sid = intent.getLongExtra(EXTRA_SESSION_ID, -1L).takeIf { it != -1L }
                val name = intent.getStringExtra(EXTRA_SESSION_NAME)
                startTrackingSession(customName = name, existingSessionId = sid)
            }
            ACTION_STOP_TRACKING -> stopTrackingSession()
            ACTION_SET_ACTIVE_SESSION -> {
                val sid = intent.getLongExtra(EXTRA_SESSION_ID, -1L)
                if (sid != -1L) setActiveSession(sid)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder {
        acquireWakeLock()
        return binder
    }

    override fun onDestroy() {
        releaseWakeLock()
        locationJob?.cancel()
        serviceScope.cancel()
        AppLog.i(TAG, "TrackingService destroyed")
        super.onDestroy()
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire()
            AppLog.i(TAG, "WakeLock acquired")
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
            AppLog.i(TAG, "WakeLock released")
        }
    }

    fun startTrackingSession(customName: String? = null, existingSessionId: Long? = null) {
        if (_trackingState.value.isRecording) {
            locationJob?.cancel()
        }

        serviceScope.launch {
            val targetId: Long
            val sessionName: String

            if (existingSessionId != null) {
                val existing = db.trackDao().getSessionById(existingSessionId)
                if (existing != null) {
                    targetId = existing.id
                    sessionName = existing.name
                    totalDistance = existing.totalDistanceMeters
                    pointCount = existing.pointCount
                    tagCount = existing.tagCount
                    db.trackDao().updateSession(existing.copy(isRecording = true))

                    val points = db.trackDao().getPointsForSession(targetId)
                    if (points.isNotEmpty()) {
                        val lastPoint = points.last()
                        lastSavedLat = lastPoint.latitude
                        lastSavedLon = lastPoint.longitude
                        lastSavedTimeMs = lastPoint.timestampEpochMs
                    } else {
                        lastSavedLat = NOT_AVAILABLE
                        lastSavedLon = NOT_AVAILABLE
                        lastSavedTimeMs = 0L
                    }
                } else {
                    val dateStr = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(System.currentTimeMillis())
                    sessionName = if (!customName.isNullOrBlank()) customName else "Track_$dateStr"
                    resetTrackingData(sessionName)
                    val sessionEntity = TrackSessionEntity(
                        name = sessionName,
                        startTimeEpochMs = System.currentTimeMillis(),
                        isRecording = true
                    )
                    targetId = db.trackDao().insertSession(sessionEntity)
                }
            } else {
                val dateStr = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(System.currentTimeMillis())
                sessionName = if (!customName.isNullOrBlank()) customName else "Track_$dateStr"
                resetTrackingData(sessionName)
                val sessionEntity = TrackSessionEntity(
                    name = sessionName,
                    startTimeEpochMs = System.currentTimeMillis(),
                    isRecording = true
                )
                targetId = db.trackDao().insertSession(sessionEntity)
            }

            currentSessionId = targetId
            currentSessionName = sessionName

            _trackingState.value = TrackingState(
                isRecording = true,
                sessionId = targetId,
                sessionName = sessionName,
                distanceMeters = totalDistance,
                durationMs = 0L,
                pointCount = pointCount,
                tagCount = tagCount,
                lastFix = _trackingState.value.lastFix
            )

            acquireWakeLock()
            withContext(Dispatchers.Main) {
                val notification = buildNotification("Recording: $sessionName")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }

            startLocationUpdates()
            AppLog.i(TAG, "Started/Resumed tracking session: $sessionName (ID: $targetId)")
        }
    }

    fun setActiveSession(sessionId: Long) {
        serviceScope.launch {
            val session = db.trackDao().getSessionById(sessionId) ?: return@launch
            currentSessionId = session.id
            currentSessionName = session.name
            totalDistance = session.totalDistanceMeters
            pointCount = session.pointCount
            tagCount = session.tagCount

            val points = db.trackDao().getPointsForSession(sessionId)
            if (points.isNotEmpty()) {
                val lastPoint = points.last()
                lastSavedLat = lastPoint.latitude
                lastSavedLon = lastPoint.longitude
                lastSavedTimeMs = lastPoint.timestampEpochMs
            } else {
                lastSavedLat = NOT_AVAILABLE
                lastSavedLon = NOT_AVAILABLE
                lastSavedTimeMs = 0L
            }

            _trackingState.value = TrackingState(
                isRecording = session.isRecording,
                sessionId = session.id,
                sessionName = session.name,
                distanceMeters = session.totalDistanceMeters,
                durationMs = session.totalDurationMs,
                pointCount = session.pointCount,
                tagCount = session.tagCount,
                lastFix = _trackingState.value.lastFix
            )
            AppLog.i(TAG, "Active session set to: ${session.name} (ID: ${session.id})")
        }
    }

    fun stopTrackingSession() {
        if (!_trackingState.value.isRecording) return

        serviceScope.launch {
            locationJob?.cancel()
            endTimeMs = System.currentTimeMillis()
            durationMs = if (startTimeMs > 0) endTimeMs - startTimeMs else 0L

            val sid = currentSessionId
            if (sid != null) {
                val existing = db.trackDao().getSessionById(sid)
                if (existing != null) {
                    val updated = existing.copy(
                        endTimeEpochMs = endTimeMs,
                        totalDistanceMeters = totalDistance,
                        movingDurationMs = movingDurationMs,
                        totalDurationMs = durationMs,
                        maxSpeedMps = maxSpeed,
                        avgSpeedMps = if (durationMs > 0) totalDistance / (durationMs / 1000f) else 0f,
                        avgMovingSpeedMps = if (movingDurationMs > 0) totalDistance / (movingDurationMs / 1000f) else 0f,
                        altitudeUpMeters = altitudeUp,
                        altitudeDownMeters = altitudeDown,
                        minLat = minLat,
                        minLon = minLon,
                        maxLat = maxLat,
                        maxLon = maxLon,
                        pointCount = pointCount,
                        tagCount = tagCount,
                        trackType = estimateTrackType(),
                        isRecording = false
                    )
                    db.trackDao().updateSession(updated)
                }
            }

            _trackingState.value = _trackingState.value.copy(
                isRecording = false
            )

            releaseWakeLock()
            withContext(Dispatchers.Main) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    fun incrementTagCount() {
        tagCount++
        _trackingState.value = _trackingState.value.copy(tagCount = tagCount)
        val sid = currentSessionId ?: return
        serviceScope.launch {
            val session = db.trackDao().getSessionById(sid)
            if (session != null) {
                db.trackDao().updateSession(session.copy(tagCount = tagCount))
            }
        }
    }

    private fun startLocationUpdates() {
        locationJob?.cancel()
        locationJob = serviceScope.launch {
            LocationProvider(this@TrackingService).updates(intervalMs = 2000L).collect { fix ->
                val acc = fix.accuracyMeters ?: STANDARD_ACCURACY
                if (acc > 50f) {
                    return@collect // Abaikan titik yang buruk (> 50m)
                }
                processLocationFix(fix)
            }
        }
    }

    private suspend fun processLocationFix(fix: LocationFix) {
        val lat = fix.latitude
        val lon = fix.longitude
        val alt = fix.altitudeMeters
        val acc = fix.accuracyMeters ?: STANDARD_ACCURACY
        val speed = fix.speedMps
        val time = fix.timestampEpochMs

        // Accuracy Filter: Ignore fixes with accuracy > 50 meters (garbage/spike filter)
        if (acc > 50f) {
            return
        }

        if (lastSavedLat != NOT_AVAILABLE && lastSavedLon != NOT_AVAILABLE && lastSavedTimeMs > 0L) {
            val lastLocation = Location("last").apply {
                latitude = lastSavedLat
                longitude = lastSavedLon
            }
            val newLocation = Location("new").apply {
                latitude = lat
                longitude = lon
            }
            val distance = lastLocation.distanceTo(newLocation)
            val timeDiffSec = (time - lastSavedTimeMs) / 1000.0f

            if (distance <= 5.0f) {
                return
            }

            // Spike filter: unnatural jump (e.g. > 50 meters in < 2 seconds)
            if (distance > SPIKE_MAX_DISTANCE_METERS && timeDiffSec < SPIKE_MIN_TIME_SECONDS) {
                AppLog.w(TAG, "GPS Spike detected: moved ${distance}m in ${timeDiffSec}s, ignoring point")
                return
            }
        }

        lastSavedLat = lat
        lastSavedLon = lon
        lastSavedTimeMs = time

        if (pointCount == 0L) {
            latitudeStart = lat
            longitudeStart = lon
            altitudeStart = alt ?: NOT_AVAILABLE
            startTimeMs = time
            lastFixTimeMs = time
            endTimeMs = time

            latitudeLastStepDistance = lat
            longitudeLastStepDistance = lon
            accuracyLastStepDistance = acc

            minLat = lat
            maxLat = lat
            minLon = lon
            maxLon = lon

            durationMs = 0L
            movingDurationMs = 0L
            totalDistance = 0f
        }

        lastFixTimeMs = endTimeMs
        endTimeMs = time

        latitudeEnd = lat
        longitudeEnd = lon
        altitudeEnd = alt ?: NOT_AVAILABLE

        // Bounding box
        minLat = minOf(minLat ?: lat, lat)
        maxLat = maxOf(maxLat ?: lat, lat)
        minLon = minOf(minLon ?: lon, lon)
        maxLon = maxOf(maxLon ?: lon, lon)

        // Duration updates
        durationMs = time - startTimeMs
        if (speed != null && speed >= MOVEMENT_SPEED_THRESHOLD && lastFixTimeMs > 0) {
            movingDurationMs += (time - lastFixTimeMs)
        }

        // Distance accumulation
        val lastLoc = Location("temp").apply {
            latitude = latitudeLastStepDistance
            longitude = longitudeLastStepDistance
        }
        val endLoc = Location("temp").apply {
            latitude = lat
            longitude = lon
        }

        distanceInProgress = lastLoc.distanceTo(endLoc)
        if (distanceInProgress > acc + accuracyLastStepDistance) {
            totalDistance += distanceInProgress
            if (distanceLastAltitude != NOT_AVAILABLE_LONG) {
                distanceLastAltitude += distanceInProgress.toLong()
            }
            distanceInProgress = 0f
            latitudeLastStepDistance = lat
            longitudeLastStepDistance = lon
            accuracyLastStepDistance = acc
        }

        // Altitude calculations
        if (alt != null) {
            altitudeFilter.load(time, alt)
            if (distanceLastAltitude == NOT_AVAILABLE_LONG) {
                distanceLastAltitude = 0L
                altitudeUp = 0.0
                altitudeDown = 0.0
                if (altitudeStart == NOT_AVAILABLE) altitudeStart = alt
                altitudeLastStepAltitude = alt
                accuracyLastStepAltitude = acc
            }

            if (altitudeLastStepAltitude != NOT_AVAILABLE) {
                altitudeInProgress = alt - altitudeLastStepAltitude
                if (abs(altitudeInProgress) > MIN_ALTITUDE_STEP && altitudeFilter.isValid() &&
                    abs(altitudeInProgress) > (SECURITY_COEFFICIENT * (accuracyLastStepAltitude + acc))
                ) {
                    if (distanceLastAltitude < 5000) {
                        val hypotenuse = sqrt(
                            (distanceLastAltitude * distanceLastAltitude).toDouble() + (altitudeInProgress * altitudeInProgress)
                        ).toFloat()
                        totalDistance = totalDistance + hypotenuse - distanceLastAltitude
                    }

                    altitudeLastStepAltitude = alt
                    accuracyLastStepAltitude = acc
                    distanceLastAltitude = 0L

                    if (altitudeInProgress > 0) altitudeUp += altitudeInProgress
                    else altitudeDown -= altitudeInProgress
                    altitudeInProgress = 0.0
                }
            }
        }

        if (speed != null && speed > maxSpeed) {
            maxSpeed = speed
        }
        pointCount++

        val sid = currentSessionId
        if (sid != null) {
            db.trackDao().insertPoint(
                TrackPointEntity(
                    sessionId = sid,
                    latitude = lat,
                    longitude = lon,
                    altitudeMeters = alt,
                    accuracyMeters = acc,
                    speedMps = speed,
                    bearingDegrees = fix.bearingDegrees,
                    timestampEpochMs = time
                )
            )

            // Periodically save session progress to DB
            val avgSpeed = if (durationMs > 0) totalDistance / (durationMs / 1000f) else 0f
            val avgMovSpeed = if (movingDurationMs > 0) totalDistance / (movingDurationMs / 1000f) else 0f
            val sessionUpdate = TrackSessionEntity(
                id = sid,
                name = currentSessionName,
                startTimeEpochMs = startTimeMs,
                endTimeEpochMs = endTimeMs,
                totalDistanceMeters = totalDistance + distanceInProgress,
                movingDurationMs = movingDurationMs,
                totalDurationMs = durationMs,
                maxSpeedMps = maxSpeed,
                avgSpeedMps = avgSpeed,
                avgMovingSpeedMps = avgMovSpeed,
                altitudeUpMeters = altitudeUp,
                altitudeDownMeters = altitudeDown,
                minLat = minLat,
                minLon = minLon,
                maxLat = maxLat,
                maxLon = maxLon,
                pointCount = pointCount,
                tagCount = tagCount,
                trackType = estimateTrackType(),
                isRecording = true
            )
            db.trackDao().updateSession(sessionUpdate)
        }

        // Update UI StateFlow
        val curSpeed = speed ?: 0f
        val currentAvg = if (durationMs > 0) totalDistance / (durationMs / 1000f) else 0f
        _trackingState.value = TrackingState(
            isRecording = true,
            sessionId = sid,
            sessionName = currentSessionName,
            distanceMeters = totalDistance + distanceInProgress,
            durationMs = durationMs,
            movingDurationMs = movingDurationMs,
            currentSpeedMps = curSpeed,
            maxSpeedMps = maxSpeed,
            avgSpeedMps = currentAvg,
            altitudeUpMeters = altitudeUp,
            altitudeDownMeters = altitudeDown,
            pointCount = pointCount,
            tagCount = tagCount,
            lastFix = fix
        )

        updateNotification()
    }

    private fun updateNotification() {
        val text = composeNotificationText()
        if (text != oldNotificationText) {
            oldNotificationText = text
            val notification = buildNotification(text)
            try {
                notificationManager.notify(NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                AppLog.w(TAG, "Notification permission missing or failed: ${e.message}")
            }
        }
    }

    private fun composeNotificationText(): String {
        val distKm = (totalDistance + distanceInProgress) / 1000f
        val durationSec = durationMs / 1000L
        val hours = durationSec / 3600
        val mins = (durationSec % 3600) / 60
        val secs = durationSec % 60
        val timeStr = if (hours > 0) String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
        else String.format(Locale.US, "%02d:%02d", mins, secs)

        return String.format(Locale.US, "Jarak: %.2f km | Waktu: %s | Pts: %d", distKm, timeStr, pointCount)
    }

    private fun buildNotification(contentText: String): Notification {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val appName = getString(R.string.app_name)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$appName - Track & Tag")
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Track & Tag GPS Tracking",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Notifikasi status perekaman rute perjalanan GPS"
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun resetTrackingData(name: String) {
        currentSessionName = name
        startTimeMs = System.currentTimeMillis()
        lastFixTimeMs = startTimeMs
        endTimeMs = startTimeMs
        totalDistance = 0f
        distanceInProgress = 0f
        distanceLastAltitude = NOT_AVAILABLE_LONG
        durationMs = 0L
        movingDurationMs = 0L
        latitudeStart = NOT_AVAILABLE
        longitudeStart = NOT_AVAILABLE
        altitudeStart = NOT_AVAILABLE
        latitudeEnd = NOT_AVAILABLE
        longitudeEnd = NOT_AVAILABLE
        altitudeEnd = NOT_AVAILABLE
        latitudeLastStepDistance = NOT_AVAILABLE
        longitudeLastStepDistance = NOT_AVAILABLE
        accuracyLastStepDistance = STANDARD_ACCURACY
        altitudeLastStepAltitude = NOT_AVAILABLE
        accuracyLastStepAltitude = STANDARD_ACCURACY
        altitudeInProgress = 0.0
        altitudeUp = 0.0
        altitudeDown = 0.0
        minLat = null
        minLon = null
        maxLat = null
        maxLon = null
        maxSpeed = 0f
        pointCount = 0L
        tagCount = 0L
        lastSavedLat = NOT_AVAILABLE
        lastSavedLon = NOT_AVAILABLE
        lastSavedTimeMs = 0L
        oldNotificationText = ""
    }

    private fun estimateTrackType(): Int {
        if (pointCount == 0L) return 0
        val avgMovSpeed = if (movingDurationMs > 0) totalDistance / (movingDurationMs / 1000f) else 0f
        return when {
            totalDistance < 15f || maxSpeed == 0f -> 0 // STEADY
            maxSpeed < (7.0f / 3.6f) -> 1 // WALK
            maxSpeed < (15.0f / 3.6f) -> if (avgMovSpeed > 8.0f / 3.6f) 3 else 1 // RUN or WALK
            maxSpeed < (50.0f / 3.6f) -> if (avgMovSpeed > 20.0f / 3.6f) 5 else 4 // CAR or BICYCLE
            else -> 5 // CAR
        }
    }

    companion object {
        const val TAG = "TrackingService"
        const val ACTION_START_TRACKING = "com.geotagcamera.action.START_TRACKING"
        const val ACTION_STOP_TRACKING = "com.geotagcamera.action.STOP_TRACKING"
        const val ACTION_SET_ACTIVE_SESSION = "com.geotagcamera.action.SET_ACTIVE_SESSION"
        const val EXTRA_SESSION_NAME = "extra_session_name"
        const val EXTRA_SESSION_ID = "extra_session_id"

        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "track_and_tag_tracking_channel"

        private const val NOT_AVAILABLE = -999999.0
        private const val NOT_AVAILABLE_LONG = -999999L
        private const val MOVEMENT_SPEED_THRESHOLD = 0.5f
        private const val STANDARD_ACCURACY = 10.0f
        private const val SECURITY_COEFFICIENT = 1.7f
        private const val MIN_ALTITUDE_STEP = 8.0
        private const val SPIKE_MAX_DISTANCE_METERS = 50.0f
        private const val SPIKE_MIN_TIME_SECONDS = 2.0f
    }
}

/**
 * Anti-spikes altitude filter helper (migrated from BasicAirData SpikesChecker.java).
 */
private class SpikesChecker(private val maxAcc: Double, private val stabTimeSec: Long) {
    private var lastTime: Long = 0L
    private var lastAltitude: Double = 0.0
    private var isValid: Boolean = true

    fun load(timeMs: Long, altitude: Double) {
        if (lastTime == 0L) {
            lastTime = timeMs
            lastAltitude = altitude
            isValid = true
            return
        }
        val dt = (timeMs - lastTime) / 1000.0
        if (dt > 0) {
            val dh = abs(altitude - lastAltitude)
            val speed = dh / dt
            isValid = speed <= maxAcc || dt >= stabTimeSec
        }
        lastTime = timeMs
        lastAltitude = altitude
    }

    fun isValid(): Boolean = isValid
}
