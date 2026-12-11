package com.geotagcamera.geotagginglocationonphoto.ui

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.geotagcamera.geotagginglocationonphoto.data.TagEntity
import com.geotagcamera.geotagginglocationonphoto.location.LocationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class ColorOption(val name: String, val hex: String, val color: Color)

val markerColorOptions = listOf(
    ColorOption("Merah", "#FF5722", Color(0xFFFF5722)),
    ColorOption("Biru", "#2196F3", Color(0xFF2196F3)),
    ColorOption("Hijau", "#4CAF50", Color(0xFF4CAF50)),
    ColorOption("Kuning", "#FFC107", Color(0xFFFFC107)),
    ColorOption("Oranye", "#FF9800", Color(0xFFFF9800)),
    ColorOption("Ungu", "#9C27B0", Color(0xFF9C27B0))
)

@Composable
fun MarkerColorPicker(
    selectedColorHex: String,
    onColorSelected: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Pilih Warna Pin Marker",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            markerColorOptions.forEach { option ->
                val isSelected = selectedColorHex.equals(option.hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(option.color)
                        .border(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.5f),
                            shape = CircleShape
                        )
                        .clickable { onColorSelected(option.hex) },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = option.name,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InputFormSheet(
    photoPath: String,
    lat: Double,
    lng: Double,
    sessionId: Long?,
    onDismiss: () -> Unit,
    onSave: (TagEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val photoFile = remember { File(photoPath) }

    var namaTiang by remember { mutableStateOf("") }
    var jenisTiang by remember { mutableStateOf("") }
    var segmenTiang by remember { mutableStateOf("") }
    var keterangan by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf("#FF5722") }

    var isLoading by remember { mutableStateOf(false) }
    var loadingMessage by remember { mutableStateOf("") }

    var showAccuracyWarning by remember { mutableStateOf(false) }
    var currentAccuracy by remember { mutableStateOf(0f) }
    var pendingTagEntity by remember { mutableStateOf<TagEntity?>(null) }

    val bitmap = remember(photoFile) {
        runCatching { BitmapFactory.decodeFile(photoFile.absolutePath) }.getOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Form Detail Tiang & Tag",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Preview",
                            modifier = Modifier
                                .size(70.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GPS Koordinat",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Lat: ${String.format(Locale.US, "%.6f", lat)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Lng: ${String.format(Locale.US, "%.6f", lng)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            OutlinedTextField(
                value = namaTiang,
                onValueChange = { namaTiang = it },
                label = { Text("Nama Tiang") },
                placeholder = { Text("Contoh: Tiang A-12") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = jenisTiang,
                onValueChange = { jenisTiang = it },
                label = { Text("Jenis Tiang") },
                placeholder = { Text("Contoh: Besi / Beton / Kayu") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = segmenTiang,
                onValueChange = { segmenTiang = it },
                label = { Text("Segmen Tiang") },
                placeholder = { Text("Contoh: Segmen 1 - Feeder") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = keterangan,
                onValueChange = { keterangan = it },
                label = { Text("Input Kabel / Keterangan") },
                placeholder = { Text("Contoh: Kabel FO 24 Core") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Catatan Tambahan (Opsional)") },
                modifier = Modifier.fillMaxWidth()
            )

            MarkerColorPicker(
                selectedColorHex = selectedColorHex,
                onColorSelected = { selectedColorHex = it }
            )

            Button(
                onClick = {
                    isLoading = true
                    loadingMessage = "Mencari sinyal GPS..."
                    scope.launch(Dispatchers.IO) {
                        val locationProvider = LocationProvider(context)
                        val freshFix = locationProvider.getFreshFix(5000L)
                        withContext(Dispatchers.Main) {
                            isLoading = false
                            if (freshFix != null) {
                                val acc = freshFix.accuracyMeters ?: Float.MAX_VALUE
                                val tag = TagEntity(
                                    sessionId = sessionId,
                                    photoPath = photoPath,
                                    latitude = freshFix.latitude,
                                    longitude = freshFix.longitude,
                                    altitudeMeters = freshFix.altitudeMeters,
                                    accuracyMeters = freshFix.accuracyMeters,
                                    timestampEpochMs = System.currentTimeMillis(),
                                    note = note.ifBlank { null },
                                    namaTiang = namaTiang.ifBlank { null },
                                    jenisTiang = jenisTiang.ifBlank { null },
                                    segmenTiang = segmenTiang.ifBlank { null },
                                    keterangan = keterangan.ifBlank { null },
                                    markerColor = selectedColorHex
                                )
                                if (acc > 20f) {
                                    currentAccuracy = acc
                                    pendingTagEntity = tag
                                    showAccuracyWarning = true
                                } else {
                                    onSave(tag)
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    "Gagal mendapatkan sinyal GPS. Coba di tempat terbuka.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                },
                enabled = !isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = loadingMessage)
                } else {
                    Text(text = "Simpan Tag")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showAccuracyWarning && pendingTagEntity != null) {
        AlertDialog(
            onDismissRequest = { showAccuracyWarning = false },
            title = { Text(text = "Peringatan Akurasi GPS") },
            text = { Text(text = "Akurasi GPS rendah (${currentAccuracy.toInt()}m). Apakah Anda yakin ingin menyimpan?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val tag = pendingTagEntity!!
                        showAccuracyWarning = false
                        pendingTagEntity = null
                        onSave(tag)
                    }
                ) {
                    Text(text = "Ya, Tetap Simpan")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAccuracyWarning = false
                        pendingTagEntity = null
                    }
                ) {
                    Text(text = "Batal")
                }
            }
        )
    }
}
