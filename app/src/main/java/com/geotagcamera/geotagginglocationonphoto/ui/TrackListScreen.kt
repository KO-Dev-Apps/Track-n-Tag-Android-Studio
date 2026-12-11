package com.geotagcamera.geotagginglocationonphoto.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.geotagcamera.geotagginglocationonphoto.data.AppDatabase
import com.geotagcamera.geotagginglocationonphoto.data.TrackSessionEntity
import com.geotagcamera.geotagginglocationonphoto.export.ExportService
import com.geotagcamera.geotagginglocationonphoto.service.ImportService
import com.geotagcamera.geotagginglocationonphoto.service.TrackingService
import com.geotagcamera.geotagginglocationonphoto.util.FileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackListScreen(
    onClose: () -> Unit,
    onSelectSession: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(context) }
    val sessions by db.trackDao().getAllSessionsFlow().collectAsState(initial = emptyList())

    var showNewTrackDialog by remember { mutableStateOf(false) }
    var newTrackName by remember { mutableStateOf("") }
    var deletingSession by remember { mutableStateOf<TrackSessionEntity?>(null) }
    var selectedTrackOption by remember { mutableStateOf<TrackSessionEntity?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val result = ImportService.importFile(context, uri)
                withContext(Dispatchers.Main) {
                    if (result.success) {
                        val message = "Berhasil mengimpor ${result.routeCount} rute dan ${result.waypointCount} waypoint dari file ${result.fileName}"
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(context, "Gagal mengimpor file track", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Daftar Track & Sesi") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                actions = {
                    IconButton(onClick = { filePickerLauncher.launch(arrayOf("*/*")) }) {
                        Icon(imageVector = Icons.Default.FileOpen, contentDescription = "Impor Track")
                    }
                }
            )
        },
        floatingActionButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExtendedFloatingActionButton(
                    onClick = {
                        filePickerLauncher.launch(
                            arrayOf(
                                "application/vnd.google-earth.kml+xml",
                                "application/gpx+xml",
                                "text/xml",
                                "*/*"
                            )
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Icon(imageVector = Icons.Default.FileOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Impor Track")
                }

                FloatingActionButton(
                    onClick = {
                        newTrackName = "Track_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        showNewTrackDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = "Mulai Track Baru")
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (sessions.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Belum ada riwayat track tersimpan.\nTekan tombol + untuk mulai track baru.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(sessions, key = { it.id }) { session ->
                        TrackItemCard(
                            session = session,
                            onClick = {
                                selectedTrackOption = session
                            },
                            onExport = {
                                scope.launch(Dispatchers.IO) {
                                    val kmzFile = ExportService.exportToKMZ(session.id, context)
                                    withContext(Dispatchers.Main) {
                                        if (kmzFile != null) {
                                            Toast.makeText(context, "Track KMZ berhasil diekspor!", Toast.LENGTH_SHORT).show()
                                            ExportService.shareFile(context, kmzFile, "application/vnd.google-earth.kmz")
                                        } else {
                                            Toast.makeText(context, "Gagal mengekspor track", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            onDelete = {
                                deletingSession = session
                            }
                        )
                    }
                }
            }
        }

        // Option Bottom Sheet when a track is clicked
        if (selectedTrackOption != null) {
            TrackOptionSheet(
                session = selectedTrackOption!!,
                onOpenTrack = {
                    val target = selectedTrackOption!!
                    selectedTrackOption = null
                    val intent = Intent(context, TrackingService::class.java).apply {
                        action = TrackingService.ACTION_SET_ACTIVE_SESSION
                        putExtra(TrackingService.EXTRA_SESSION_ID, target.id)
                    }
                    context.startService(intent)
                    Toast.makeText(context, "Sesi aktif diubah ke: ${target.name}", Toast.LENGTH_SHORT).show()
                    onSelectSession(target.id)
                    onClose()
                },
                onExportTrack = {
                    val target = selectedTrackOption!!
                    selectedTrackOption = null
                    scope.launch(Dispatchers.IO) {
                        val kmzFile = ExportService.exportToKMZ(target.id, context)
                        withContext(Dispatchers.Main) {
                            if (kmzFile != null) {
                                Toast.makeText(context, "Track KMZ berhasil diekspor!", Toast.LENGTH_SHORT).show()
                                ExportService.shareFile(context, kmzFile, "application/vnd.google-earth.kmz")
                            } else {
                                Toast.makeText(context, "Gagal mengekspor track", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onDeleteTrack = {
                    val target = selectedTrackOption!!
                    selectedTrackOption = null
                    deletingSession = target
                },
                onDismiss = { selectedTrackOption = null }
            )
        }

        if (deletingSession != null) {
            AlertDialog(
                onDismissRequest = { deletingSession = null },
                title = { Text(text = "Hapus Track") },
                text = { Text(text = "Hapus track ini beserta seluruh foto dan titik koordinatnya? Tindakan ini tidak dapat dibatalkan.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val target = deletingSession!!
                            deletingSession = null
                            scope.launch(Dispatchers.IO) {
                                val tags = db.trackDao().getTagsForSession(target.id)
                                tags.forEach { tag ->
                                    runCatching { File(tag.photoPath).delete() }
                                }
                                runCatching { FileHelper.getTagsPhotosDir(context, target.name).deleteRecursively() }
                                db.trackDao().deleteSessionById(target.id)
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(context, "Track '${target.name}' dan semua fotonya berhasil dihapus", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Text(text = "Ya", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { deletingSession = null }) {
                        Text(text = "Batal")
                    }
                }
            )
        }

        if (showNewTrackDialog) {
            AlertDialog(
                onDismissRequest = { showNewTrackDialog = false },
                title = { Text(text = "Mulai Track Baru") },
                text = {
                    OutlinedTextField(
                        value = newTrackName,
                        onValueChange = { newTrackName = it },
                        label = { Text("Nama Track") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val name = newTrackName.trim().ifBlank { "Track_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) }
                            showNewTrackDialog = false
                            val intent = Intent(context, TrackingService::class.java).apply {
                                action = TrackingService.ACTION_START_TRACKING
                                putExtra(TrackingService.EXTRA_SESSION_NAME, name)
                            }
                            context.startService(intent)
                            onClose()
                        }
                    ) {
                        Text("Mulai")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showNewTrackDialog = false }) {
                        Text("Batal")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackOptionSheet(
    session: TrackSessionEntity,
    onOpenTrack: () -> Unit,
    onExportTrack: () -> Unit,
    onDeleteTrack: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Opsi Track: ${session.name.ifBlank { "Track" }}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )

            Button(
                onClick = onOpenTrack,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Lanjutkan / Buka Track")
            }

            OutlinedButton(
                onClick = onExportTrack,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Default.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Ekspor Data (KML / KMZ)")
            }

            Button(
                onClick = onDeleteTrack,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Default.Delete, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Hapus Track")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun TrackItemCard(
    session: TrackSessionEntity,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val db = remember { AppDatabase.get(context) }
    val tagCount by db.trackDao().getTagCountFlow(session.id).collectAsState(initial = session.tagCount.toInt())

    val dateStr = remember(session.startTimeEpochMs) {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(session.startTimeEpochMs))
    }
    val distanceKm = session.totalDistanceMeters / 1000f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (session.isImported) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = "Impor",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = session.name.ifBlank { "Track Tanpa Nama" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (session.isImported) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (session.isImported) {
                        Text(
                            text = "IMPOR",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (session.isRecording) {
                        Text(
                            text = "AKTIF",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Waktu: $dateStr",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Jarak: ${String.format(Locale.US, "%.2f km", distanceKm)}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Points: ${session.pointCount}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Foto Tag: $tagCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {

                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onDelete) {
                    Icon(imageVector = Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}
