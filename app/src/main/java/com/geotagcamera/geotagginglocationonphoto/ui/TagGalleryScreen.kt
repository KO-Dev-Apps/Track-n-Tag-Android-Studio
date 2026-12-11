package com.geotagcamera.geotagginglocationonphoto.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Place
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val hasPhoto = tag.photoPath.isNotBlank() && File(tag.photoPath).exists()
    Card(
        modifier = Modifier
            .size(110.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (hasPhoto) {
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
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = tag.namaTiang.takeIf { !it.isNullOrBlank() } ?: "Waypoint",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TagDetailDialog(tag: TagEntity, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { AppDatabase.get(context) }

    var isEditing by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    var namaTiangInput by remember(tag) { mutableStateOf(tag.namaTiang.orEmpty()) }
    var jenisTiangInput by remember(tag) { mutableStateOf(tag.jenisTiang.orEmpty()) }
    var segmenTiangInput by remember(tag) { mutableStateOf(tag.segmenTiang.orEmpty()) }
    var keteranganInput by remember(tag) { mutableStateOf(tag.keterangan.orEmpty()) }
    var noteInput by remember(tag) { mutableStateOf(tag.note.orEmpty()) }
    var markerColorInput by remember(tag) { mutableStateOf(tag.markerColor ?: "#FF5722") }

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
                        text = if (isEditing) "Edit Detail Tag" else (tag.namaTiang ?: "Detail Foto Tag"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Tutup")
                    }
                }

                val hasPhoto = tag.photoPath.isNotBlank() && File(tag.photoPath).exists()
                if (hasPhoto) {
                    AsyncImage(
                        model = imageModel,
                        contentDescription = "Full Photo",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(12.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Waypoint / Placemark Impor (Tanpa Foto)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (!isEditing) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Nama Tiang: ${tag.namaTiang ?: "-"}",
                            style = MaterialTheme.typography.bodyMedium
                        )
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { isEditing = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit Data")
                        }

                        Button(
                            onClick = { showDeleteConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.Delete, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Hapus Foto")
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = namaTiangInput,
                        onValueChange = { namaTiangInput = it },
                        label = { Text("Nama Tiang") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = jenisTiangInput,
                        onValueChange = { jenisTiangInput = it },
                        label = { Text("Jenis Tiang") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = segmenTiangInput,
                        onValueChange = { segmenTiangInput = it },
                        label = { Text("Segmen Tiang") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = keteranganInput,
                        onValueChange = { keteranganInput = it },
                        label = { Text("Input Kabel / Keterangan") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text("Catatan Tambahan") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    MarkerColorPicker(
                        selectedColorHex = markerColorInput,
                        onColorSelected = { markerColorInput = it }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    val updated = tag.copy(
                                        namaTiang = namaTiangInput.ifBlank { null },
                                        jenisTiang = jenisTiangInput.ifBlank { null },
                                        segmenTiang = segmenTiangInput.ifBlank { null },
                                        keterangan = keteranganInput.ifBlank { null },
                                        note = noteInput.ifBlank { null },
                                        markerColor = markerColorInput
                                    )
                                    db.trackDao().updateTag(updated)
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(context, "Detail tag berhasil diperbarui!", Toast.LENGTH_SHORT).show()
                                        isEditing = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Simpan")
                        }

                        OutlinedButton(
                            onClick = { isEditing = false },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Batal")
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Hapus Foto Tag") },
            text = { Text("Apakah Anda yakin ingin menghapus foto tag ini? File gambar dan data di database akan dihapus secara permanen.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            val file = File(tag.photoPath)
                            if (file.exists()) {
                                file.delete()
                            }
                            db.trackDao().deleteTagById(tag.id)
                            withContext(Dispatchers.Main) {
                                Toast.makeText(context, "Foto tag berhasil dihapus", Toast.LENGTH_SHORT).show()
                                showDeleteConfirm = false
                                onDismiss()
                            }
                        }
                    }
                ) {
                    Text("Ya, Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

private fun photoImageModel(photoPath: String): Any {
    val uri = Uri.parse(photoPath)
    return if (uri.scheme == "content" || uri.scheme == "file") uri else File(photoPath)
}
