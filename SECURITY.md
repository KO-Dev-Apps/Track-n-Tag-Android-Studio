# Security Policy

## Supported versions

Only the latest release gets security fixes. If you're on an older version, update first and check whether the problem still happens.

| Version | Supported |
|---|---|
| Latest release (currently 1.4.x) | Yes |
| Anything older | No |

## Reporting a vulnerability

Please report security problems privately through GitHub's private vulnerability reporting:

**[Report a vulnerability](https://github.com/konkomaji/geotagcamera/security/advisories/new)** (Security tab → Advisories → Report a vulnerability)

Don't open a public issue or pull request for a security problem until a fix is out.

A useful report includes:
- The app version and Android version you tested on
- What you did, step by step, and what happened
- A sample file or proof of concept if you have one (for example a photo that verifies when it shouldn't)
- What you think the impact is

This is maintained by one person in their spare time, so there is no bug bounty and no guaranteed response time. I aim to acknowledge reports within a week and will keep you updated in the advisory. Once a fix is released, the advisory is published and you're credited unless you'd rather not be.

## In scope

- **Signature and verification bypass.** Any way to make an edited image show as verified, to make an unedited signed image fail in a way that could be abused, or to crash or confuse the verifier with a crafted file. Before reporting, read [How photo verification works](README.md#how-photo-verification-works): stripping the proof and re-signing with your own key is a documented limit, not a bug (the key fingerprint shown on verification is there so people can spot it), and so is editing EXIF fields other than the signed latitude, longitude and time (for example altitude or accuracy), which are outside the proof. A way to change the EXIF GPS latitude, longitude or time and still get a pass is in scope.
- **Location and EXIF leakage.** Location, address or other personal data leaving the device in a way that isn't documented in [PRIVACY.md](PRIVACY.md) (for example the map or weather making requests while switched off, weather requests carrying more than the rounded position, or location being read when the camera screen isn't visible), or being written into the stamp when the user turned that field off.
- **Share intent handling.** The app accepts `image/*` through Android's share sheet for verification. Crafted intents or files that make the app read files it shouldn't, crash, hang, or leak data are in scope.
- Anything else that lets another app or a remote party read the app's private data or the signing key.

## Out of scope

- Spoofed GPS or a wrong device clock being stamped. The app records what the phone reports.
- Attacks that need a rooted or already compromised device.
- Issues in Android, Google Play services, MapLibre, OpenFreeMap or Open-Meteo themselves. Report those upstream.

// MapScreen.kt
package com.geotagcamera.geotagginglocationonphoto.ui

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Color
import android.os.IBinder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.geotagcamera.geotagginglocationonphoto.ui.permissions.hasCameraPermission
import com.geotagcamera.geotagginglocationonphoto.ui.permissions.hasLocationPermission
import com.geotagcamera.geotagginglocationonphoto.export.ExportService
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.geotagcamera.geotagginglocationonphoto.data.AppDatabase
import com.geotagcamera.geotagginglocationonphoto.data.TagEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackPointEntity
import com.geotagcamera.geotagginglocationonphoto.data.TrackSessionEntity
import com.geotagcamera.geotagginglocationonphoto.location.map.MapEngine
import com.geotagcamera.geotagginglocationonphoto.service.TrackingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.annotations.PolylineOptions
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MapScreen(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(context) }

    var trackingService by remember { mutableStateOf<TrackingService?>(null) }
    var isBound by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val binder = service as? TrackingService.LocalBinder
                trackingService = binder?.getService()
                isBound = true
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                trackingService = null
                isBound = false
            }
        }

        val intent = Intent(context, TrackingService::class.java)
        context.bindService(intent, connection, Context.BIND_AUTO_CREATE)

        onDispose {
            if (isBound) {
                context.unbindService(connection)
                isBound = false
            }
        }
    }

    val trackingState by trackingService?.trackingState?.collectAsState()
        ?: remember { mutableStateOf(TrackingService.TrackingState()) }

    val trackSessions by db.trackDao().getAllSessionsFlow().collectAsState(initial = emptyList())
    val activeSessionId = trackingState.sessionId
    var trackPoints by remember { mutableStateOf<List<TrackPointEntity>>(emptyList()) }
    var tagEntities by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    val latestTagEntities = rememberUpdatedState(tagEntities)

    LaunchedEffect(activeSessionId) {
        if (activeSessionId != null) {
            launch {
                db.trackDao().getPointsForSessionFlow(activeSessionId).collect { points ->
                    trackPoints = points
                }
            }
            launch {
                db.trackDao().getTagsForSessionFlow(activeSessionId).collect { tags ->
                    tagEntities = tags
                }
            }
        } else {
            trackPoints = emptyList()
            tagEntities = emptyList()
        }
    }

    var showTagCamera by remember { mutableStateOf(false) }
    var showForm by remember { mutableStateOf(false) }
    var capturedPath by remember { mutableStateOf("") }
    var capturedLat by remember { mutableStateOf(0.0) }
    var capturedLng by remember { mutableStateOf(0.0) }
    var showStartTrackingDialog by remember { mutableStateOf(false) }
    var trackNameInput by remember { mutableStateOf("") }
    var showStopConfirmationDialog by remember { mutableStateOf(false) }
    var showExportMenuDialog by remember { mutableStateOf(false) }
    var showTrackListScreen by remember { mutableStateOf(false) }
    var showTrackSelectorSheet by remember { mutableStateOf(false) }
    var showTagGalleryScreen by remember { mutableStateOf(false) }
    var selectedMarkerTag by remember { mutableStateOf<TagEntity?>(null) }
    var pendingSessionId by remember { mutableStateOf<Long?>(null) }

    val launchCamera = {
        showTagCamera = true
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted =
            permissions[Manifest.permission.CAMERA] == true || hasCameraPermission(context)
        val locationGranted =
            permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                hasLocationPermission(context)

        if (cameraGranted && locationGranted) {
            launchCamera()
        } else {
            Toast.makeText(
                context,
                "Izin Kamera dan Lokasi diperlukan untuk Ambil Tag",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapEngine.ensureInit(ctx)
                MapView(ctx).apply {
                    onCreate(null)
                    getMapAsync { map ->
                        mapLibreMap = map
                        map.setStyle(MapEngine.STYLE_URL)
                        map.setOnMarkerClickListener { marker ->
                            val clickedTag = latestTagEntities.value.find {
                                it.id.toString() == marker.snippet
                            }
                            if (clickedTag != null) {
                                selectedMarkerTag = clickedTag
                                true
                            } else {
                                false
                            }
                        }
                    }
                }
            },
            update = {
                val map = mapLibreMap ?: return@AndroidView
                map.clear()

                if (trackPoints.size >= 2) {
                    val latLngs = trackPoints.map { LatLng(it.latitude, it.longitude) }
                    map.addPolyline(
                        PolylineOptions()
                            .addAll(latLngs)
                            .color(Color.RED)
                            .width(5f)
                    )
                }

                tagEntities.forEach { tag ->
                    map.addMarker(
                        MarkerOptions()
                            .position(LatLng(tag.latitude, tag.longitude))
                            .title(tag.namaTiang ?: "Tag Foto")
                            .snippet(tag.id.toString())
                    )
                }

                val lastPoint = trackPoints.lastOrNull()
                if (lastPoint != null) {
                    val position = LatLng(lastPoint.latitude, lastPoint.longitude)
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(position, 15.0))
                }
            }
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { showTrackSelectorSheet = true },
                shape = RoundedCornerShape(24.dp)
            ) {
                Text(
                    text = trackingState.sessionName.takeIf { it.isNotBlank() }
                        ?.let { "Track: $it" } ?: "Pilih Track"
                )
            }
            IconButton(
                onClick = { showTagGalleryScreen = true },
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .padding(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = "Galeri Tag",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            AnimatedVisibility(visible = trackingState.isRecording) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Track: ${trackingState.sessionName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Jarak: ${
                                    String.format(
                                        Locale.US,
                                        "%.2f",
                                        trackingState.distanceMeters / 1000f
                                    )
                                } km"
                            )
                            Text(text = "Waktu: ${formatDuration(trackingState.durationMs)}")
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = "Points: ${trackingState.pointCount}")
                            Text(text = "Foto Tag: ${trackingState.tagCount}")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.background.copy(alpha = 0.8f),
                        RoundedCornerShape(24.dp)
                    )
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!trackingState.isRecording) {
                    Button(
                        onClick = {
                            trackNameInput = ""
                            showStartTrackingDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Mulai Track")
                    }
                } else {
                    Button(
                        onClick = {
                            pendingSessionId = activeSessionId
                            showStopConfirmationDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Berhenti")
                    }
                }

                Button(
                    onClick = {
                        if (trackingService == null) {
                            Toast.makeText(
                                context,
                                "Layanan tracking belum siap",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@Button
                        }
                        if (hasCameraPermission(context) && hasLocationPermission(context)) {
                            launchCamera()
                        } else {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.CAMERA,
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(imageVector = Icons.Default.CameraAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Ambil Tag")
                }

                IconButton(
                    onClick = { showTrackListScreen = true },
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FormatListBulleted,
                        contentDescription = "Daftar Track",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (showStartTrackingDialog) {
            AlertDialog(
                onDismissRequest = { showStartTrackingDialog = false },
                title = { Text(text = "Mulai Tracking Baru") },
                text = {
                    Column {
                        Text(
                            text = "Masukkan nama track / sesi (opsional):",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = trackNameInput,
                            onValueChange = { trackNameInput = it },
                            placeholder = {
                                val defaultFormat =
                                    SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                Text(text = "Track_$defaultFormat")
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val defaultFormat =
                                SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            val name =
                                trackNameInput.trim().ifBlank { "Track_$defaultFormat" }
                            val intent = Intent(context, TrackingService::class.java).apply {
                                action = TrackingService.ACTION_START_TRACKING
                                putExtra(TrackingService.EXTRA_SESSION_NAME, name)
                            }
                            context.startService(intent)
                            showStartTrackingDialog = false
                        }
                    ) {
                        Text(text = "Mulai")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showStartTrackingDialog = false }) {
                        Text(text = "Batal")
                    }
                }
            )
        }

        if (showStopConfirmationDialog) {
            AlertDialog(
                onDismissRequest = { showStopConfirmationDialog = false },
                title = { Text(text = "Simpan Track & Ekspor?") },
                text = {
                    Text(text = "Apakah Anda ingin mengekspor data track ini sebelum berhenti?")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showStopConfirmationDialog = false
                            showExportMenuDialog = true
                        }
                    ) {
                        Text(text = "Ya, Ekspor...")
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                showStopConfirmationDialog = false
                                val intent = Intent(context, TrackingService::class.java).apply {
                                    action = TrackingService.ACTION_STOP_TRACKING
                                }
                                context.startService(intent)
                            }
                        ) {
                            Text(text = "Simpan Saja")
                        }
                        TextButton(onClick = { showStopConfirmationDialog = false }) {
                            Text(text = "Batal")
                        }
                    }
                }
            )
        }

        if (showExportMenuDialog) {
            AlertDialog(
                onDismissRequest = { showExportMenuDialog = false },
                title = { Text(text = "Pilih Format Ekspor") },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                showExportMenuDialog = false
                                scope.launch(Dispatchers.IO) {
                                    val sid = pendingSessionId ?: activeSessionId
                                    if (sid != null) {
                                        val file = ExportService.exportFormat(context, sid, "kml")
                                        withContext(Dispatchers.Main) {
                                            if (file != null) {
                                                Toast.makeText(
                                                    context,
                                                    "KML berhasil diekspor ke folder Exports!",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                ExportService.shareFile(
                                                    context,
                                                    file,
                                                    "application/vnd.google-earth.kml+xml"
                                                )
                                            }
                                        }
                                    }
                                    val intent = Intent(context, TrackingService::class.java).apply {
                                        action = TrackingService.ACTION_STOP_TRACKING
                                    }
                                    context.startService(intent)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Ekspor KML")
                        }

                        Button(
                            onClick = {
                                showExportMenuDialog = false
                                scope.launch(Dispatchers.IO) {
                                    val sid = pendingSessionId ?: activeSessionId
                                    if (sid != null) {
                                        val file = ExportService.exportFormat(context, sid, "gpx")
                                        withContext(Dispatchers.Main) {
                                            if (file != null) {
                                                Toast.makeText(
                                                    context,
                                                    "GPX berhasil diekspor ke folder Exports!",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                ExportService.shareFile(
                                                    context,
                                                    file,
                                                    "application/gpx+xml"
                                                )
                                            }
                                        }
                                    }
                                    val intent = Intent(context, TrackingService::class.java).apply {
                                        action = TrackingService.ACTION_STOP_TRACKING
                                    }
                                    context.startService(intent)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Ekspor GPX")
                        }

                        Button(
                            onClick = {
                                showExportMenuDialog = false
                                scope.launch(Dispatchers.IO) {
                                    val sid = pendingSessionId ?: activeSessionId
                                    if (sid != null) {
                                        val file = ExportService.exportFormat(context, sid, "csv")
                                        withContext(Dispatchers.Main) {
                                            if (file != null) {
                                                Toast.makeText(
                                                    context,
                                                    "CSV berhasil diekspor ke folder Exports!",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                ExportService.shareFile(context, file, "text/csv")
                                            }
                                        }
                                    }
                                    val intent = Intent(context, TrackingService::class.java).apply {
                                        action = TrackingService.ACTION_STOP_TRACKING
                                    }
                                    context.startService(intent)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Ekspor CSV")
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = {
                            showExportMenuDialog = false
                            val intent = Intent(context, TrackingService::class.java).apply {
                                action = TrackingService.ACTION_STOP_TRACKING
                            }
                            context.startService(intent)
                        }
                    ) {
                        Text(text = "Lewati / Berhenti")
                    }
                }
            )
        }

        if (showTagCamera) {
            TagCameraScreen(
                currentFix = trackingState.lastFix,
                sessionName = trackingState.sessionName.ifBlank { "Track" },
                onPhotoCaptured = { file, fix, _ ->
                    showTagCamera = false
                    capturedPath = file.absolutePath
                    capturedLat = fix.latitude
                    capturedLng = fix.longitude
                    showForm = true
                },
                onClose = { showTagCamera = false }
            )
        }

        if (showForm) {
            InputFormSheet(
                photoPath = capturedPath,
                lat = capturedLat,
                lng = capturedLng,
                sessionId = activeSessionId,
                onDismiss = {
                    File(capturedPath).delete()
                    showForm = false
                },
                onSave = { tagEntity ->
                    scope.launch(Dispatchers.IO) {
                        db.trackDao().insertTag(tagEntity)
                        trackingService?.incrementTagCount()
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "Tag & Detail Tiang Berhasil Disimpan!",
                                Toast.LENGTH_SHORT
                            ).show()
                            showForm = false
                        }
                    }
                }
            )
        }

        if (showTrackListScreen) {
            TrackListScreen(onClose = { showTrackListScreen = false })
        }

        if (showTrackSelectorSheet) {
            TrackSelectorBottomSheet(
                sessions = trackSessions,
                activeSessionId = activeSessionId,
                onDismiss = { showTrackSelectorSheet = false },
                onSelectSession = { sessionId ->
                    if (trackingState.isRecording && sessionId != activeSessionId) {
                        Toast.makeText(
                            context,
                            "Hentikan track yang sedang direkam sebelum berpindah sesi.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        if (trackingService != null) {
                            trackingService?.setActiveSession(sessionId)
                        } else {
                            val intent = Intent(context, TrackingService::class.java).apply {
                                action = TrackingService.ACTION_SET_ACTIVE_SESSION
                                putExtra(TrackingService.EXTRA_SESSION_ID, sessionId)
                            }
                            context.startService(intent)
                        }
                        showTrackSelectorSheet = false
                    }
                },
                onCreateTrack = {
                    if (trackingState.isRecording) {
                        Toast.makeText(
                            context,
                            "Hentikan track yang sedang direkam sebelum membuat track baru.",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        showTrackSelectorSheet = false
                        trackNameInput = ""
                        showStartTrackingDialog = true
                    }
                }
            )
        }

        if (showTagGalleryScreen) {
            TagGalleryScreen(
                sessionId = activeSessionId,
                onClose = { showTagGalleryScreen = false }
            )
        }

        if (selectedMarkerTag != null) {
            TagDetailDialog(
                tag = selectedMarkerTag!!,
                onDismiss = { selectedMarkerTag = null }
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TrackSelectorBottomSheet(
    sessions: List<TrackSessionEntity>,
    activeSessionId: Long?,
    onDismiss: () -> Unit,
    onSelectSession: (Long) -> Unit,
    onCreateTrack: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Pilih Track",
                style = MaterialTheme.typography.titleLarge
            )

            Button(
                onClick = onCreateTrack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Buat Track Baru")
            }

            if (sessions.isEmpty()) {
                Text(
                    text = "Belum ada track tersimpan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSession(session.id) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (session.id == activeSessionId) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.name.ifBlank { "Track Tanpa Nama" },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "${session.pointCount} titik | ${session.tagCount} tag",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (session.id == activeSessionId) {
                                    Text(
                                        text = "Aktif",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSec = durationMs / 1000L
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%02d:%02d", m, s)
}

// TagGalleryScreen.kt
package com.geotagcamera.geotagginglocationonphoto.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.geotagcamera.geotagginglocationonphoto.data.AppDatabase
import com.geotagcamera.geotagginglocationonphoto.data.TagEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagGalleryScreen(
    sessionId: Long? = null,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val tagsFlow = remember(sessionId) {
        if (sessionId != null) db.trackDao().getTagsForSessionFlow(sessionId)
        else db.trackDao().getAllTagsFlow()
    }
    val tags by tagsFlow.collectAsState(initial = emptyList())
    val sessions by db.trackDao().getAllSessionsFlow().collectAsState(initial = emptyList())

    val sessionMap = remember(sessions) { sessions.associateBy { it.id } }
    val groupedTags = remember(tags, sessionMap) {
        tags.groupBy { tag ->
            tag.sessionId?.let { sessionMap[it]?.name } ?: "Tanpa Sesi (Mandiri)"
        }
    }

    var selectedTag by remember { mutableStateOf<TagEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "Galeri Tag & Segmen Tiang") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Kembali"
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (tags.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Belum ada foto tag tersimpan untuk sesi ini.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    groupedTags.forEach { (sessionName, sessionTags) ->
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(3) }) {
                            Text(
                                text = "📁 $sessionName (${sessionTags.size} Foto)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }

                        items(sessionTags, key = { it.id }) { tag ->
                            TagGridItem(tag = tag, onClick = { selectedTag = tag })
                        }
                    }
                }
            }
        }
    }

    selectedTag?.let { tag ->
        TagDetailDialog(tag = tag, onDismiss = { selectedTag = null })
    }
}

@Composable
fun TagGridItem(tag: TagEntity, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .size(110.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = photoImageModel(tag.photoPath),
                contentDescription = tag.namaTiang ?: "Tag Photo",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            if (!tag.namaTiang.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                ) {
                    Text(
                        text = tag.namaTiang,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun TagDetailDialog(tag: TagEntity, onDismiss: () -> Unit) {
    val dateStr = remember(tag.timestampEpochMs) {
        SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault())
            .format(Date(tag.timestampEpochMs))
    }
    val imageModel = remember(tag.photoPath) { photoImageModel(tag.photoPath) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tag.namaTiang ?: "Detail Foto Tag",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                AsyncImage(
                    model = imageModel,
                    contentDescription = "Full Photo",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Jenis Tiang: ${tag.jenisTiang ?: "-"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Segmen: ${tag.segmenTiang ?: "-"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Keterangan / Kabel: ${tag.keterangan ?: "-"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Koordinat: ${
                            String.format(
                                Locale.US,
                                "%.6f",
                                tag.latitude
                            )
                        }, ${String.format(Locale.US, "%.6f", tag.longitude)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Waktu: $dateStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!tag.note.isNullOrBlank()) {
                        Text(
                            text = "Catatan: ${tag.note}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

private fun photoImageModel(photoPath: String): Any {
    val uri = Uri.parse(photoPath)
    return if (uri.scheme == "content" || uri.scheme == "file") uri else File(photoPath)
}