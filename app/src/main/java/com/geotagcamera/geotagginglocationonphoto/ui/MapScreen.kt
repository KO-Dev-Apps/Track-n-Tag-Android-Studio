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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import com.geotagcamera.geotagginglocationonphoto.util.FileHelper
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

    val trackPointsFlow = remember(activeSessionId) {
        if (activeSessionId != null) db.trackDao().getPointsForSessionFlow(activeSessionId)
        else kotlinx.coroutines.flow.flowOf(emptyList())
    }
    val trackPoints by trackPointsFlow.collectAsState(initial = emptyList())

    val tagEntitiesFlow = remember(activeSessionId) {
        if (activeSessionId != null) db.trackDao().getTagsForSessionFlow(activeSessionId)
        else db.trackDao().getAllTagsFlow()
    }
    val tagEntities by tagEntitiesFlow.collectAsState(initial = emptyList())
    val latestTagEntities = rememberUpdatedState(tagEntities)

    val activeTagCountFlow = remember(activeSessionId) {
        if (activeSessionId != null) db.trackDao().getTagCountFlow(activeSessionId)
        else kotlinx.coroutines.flow.flowOf(0)
    }
    val activeTagCount by activeTagCountFlow.collectAsState(initial = trackingState.tagCount.toInt())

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

    LaunchedEffect(mapLibreMap, tagEntities, trackPoints) {
        val map = mapLibreMap ?: return@LaunchedEffect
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
    }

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
            if (activeSessionId != null) {
                IconButton(
                    onClick = { showExportMenuDialog = true },
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "Ekspor Track",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                            Text(text = "Foto Tag: $activeTagCount")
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
                            if (activeSessionId != null) {
                                val intent = Intent(context, TrackingService::class.java).apply {
                                    action = TrackingService.ACTION_START_TRACKING
                                    putExtra(TrackingService.EXTRA_SESSION_ID, activeSessionId)
                                }
                                context.startService(intent)
                            } else {
                                trackNameInput = ""
                                showStartTrackingDialog = true
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = if (activeSessionId != null) "Lanjut Track" else "Mulai Track")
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
                title = { Text(text = "Ekspor Data Track (${trackingState.sessionName})") },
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
                                        val file = ExportService.exportToKML(sid, context)
                                        withContext(Dispatchers.Main) {
                                            if (file != null) {
                                                Toast.makeText(context, "File berhasil disimpan di ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                                ExportService.shareFile(context, file, "application/vnd.google-earth.kml+xml")
                                            } else {
                                                Toast.makeText(context, "Gagal mengekspor KML", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Ekspor ke KML")
                        }

                        Button(
                            onClick = {
                                showExportMenuDialog = false
                                scope.launch(Dispatchers.IO) {
                                    val sid = pendingSessionId ?: activeSessionId
                                    if (sid != null) {
                                        val file = ExportService.exportToGPX(sid, context)
                                        withContext(Dispatchers.Main) {
                                            if (file != null) {
                                                Toast.makeText(context, "File berhasil disimpan di ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                                ExportService.shareFile(context, file, "application/gpx+xml")
                                            } else {
                                                Toast.makeText(context, "Gagal mengekspor GPX", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Ekspor ke GPX")
                        }

                        Button(
                            onClick = {
                                showExportMenuDialog = false
                                scope.launch(Dispatchers.IO) {
                                    val sid = pendingSessionId ?: activeSessionId
                                    if (sid != null) {
                                        val file = ExportService.exportToCSV(sid, context)
                                        withContext(Dispatchers.Main) {
                                            if (file != null) {
                                                Toast.makeText(context, "File berhasil disimpan di ${file.absolutePath}", Toast.LENGTH_LONG).show()
                                                ExportService.shareFile(context, file, "text/csv")
                                            } else {
                                                Toast.makeText(context, "Gagal mengekspor CSV", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(text = "Ekspor ke CSV")
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showExportMenuDialog = false }) {
                        Text(text = "Tutup")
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
                onExportSession = { sessionId ->
                    showTrackSelectorSheet = false
                    pendingSessionId = sessionId
                    showExportMenuDialog = true
                },
                onDeleteSession = { session ->
                    showTrackSelectorSheet = false
                    scope.launch(Dispatchers.IO) {
                        val tags = db.trackDao().getTagsForSession(session.id)
                        tags.forEach { tag ->
                            runCatching { File(tag.photoPath).delete() }
                        }
                        runCatching { FileHelper.getTagsPhotosDir(context, session.name).deleteRecursively() }
                        db.trackDao().deleteSessionById(session.id)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "Track '${session.name}' dan semua fotonya berhasil dihapus", Toast.LENGTH_SHORT).show()
                        }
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
    onExportSession: (Long) -> Unit,
    onDeleteSession: (TrackSessionEntity) -> Unit,
    onCreateTrack: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedOptionSession by remember { mutableStateOf<TrackSessionEntity?>(null) }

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
                        TrackItemInfoRow(
                            session = session,
                            isActive = session.id == activeSessionId,
                            onClick = { selectedOptionSession = session }
                        )
                    }
                }
            }
        }
    }

    if (selectedOptionSession != null) {
        TrackOptionSheet(
            session = selectedOptionSession!!,
            onOpenTrack = {
                val sid = selectedOptionSession!!.id
                selectedOptionSession = null
                onSelectSession(sid)
                onDismiss()
            },
            onExportTrack = {
                val sid = selectedOptionSession!!.id
                selectedOptionSession = null
                onExportSession(sid)
            },
            onDeleteTrack = {
                val target = selectedOptionSession!!
                selectedOptionSession = null
                onDeleteSession(target)
            },
            onDismiss = { selectedOptionSession = null }
        )
    }
}

@Composable
private fun TrackItemInfoRow(
    session: TrackSessionEntity,
    isActive: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val tagCount by db.trackDao().getTagCountFlow(session.id).collectAsState(initial = session.tagCount.toInt())

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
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
                    text = "${session.pointCount} titik | $tagCount tag",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isActive) {
                Text(
                    text = "Aktif",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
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
