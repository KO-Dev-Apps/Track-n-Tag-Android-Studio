package com.geotagcamera.geotagginglocationonphoto.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.geotagcamera.geotagginglocationonphoto.data.TagEntity
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagFormScreen(
    photoPath: String,
    latitude: Double,
    longitude: Double,
    onSave: (TagEntity) -> Unit,
    onCancel: () -> Unit
) {
    val photoFile = remember { File(photoPath) }
    var namaTiang by remember { mutableStateOf("") }
    var jenisTiang by remember { mutableStateOf("") }
    var segmenTiang by remember { mutableStateOf("") }
    var keterangan by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var selectedColorHex by remember { mutableStateOf("#FF5722") }

    val bitmap = remember(photoFile) {
        runCatching { BitmapFactory.decodeFile(photoFile.absolutePath) }.getOrNull()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = "Form Detail Tag Foto") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Batal")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val tag = TagEntity(
                                sessionId = null,
                                photoPath = photoPath,
                                latitude = latitude,
                                longitude = longitude,
                                timestampEpochMs = System.currentTimeMillis(),
                                note = note.ifBlank { null },
                                namaTiang = namaTiang.ifBlank { null },
                                jenisTiang = jenisTiang.ifBlank { null },
                                segmenTiang = segmenTiang.ifBlank { null },
                                keterangan = keterangan.ifBlank { null },
                                markerColor = selectedColorHex
                            )
                            onSave(tag)
                        }
                    ) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = "Simpan")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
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
                                .size(90.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "GPS Koordinat", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = "Lat: ${String.format(Locale.US, "%.6f", latitude)}", style = MaterialTheme.typography.bodySmall)
                        Text(text = "Lon: ${String.format(Locale.US, "%.6f", longitude)}", style = MaterialTheme.typography.bodySmall)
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
                    val tag = TagEntity(
                        sessionId = null,
                        photoPath = photoPath,
                        latitude = latitude,
                        longitude = longitude,
                        timestampEpochMs = System.currentTimeMillis(),
                        note = note.ifBlank { null },
                        namaTiang = namaTiang.ifBlank { null },
                        jenisTiang = jenisTiang.ifBlank { null },
                        segmenTiang = segmenTiang.ifBlank { null },
                        keterangan = keterangan.ifBlank { null },
                        markerColor = selectedColorHex
                    )
                    onSave(tag)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(text = "Simpan Tag ke Database")
            }
        }
    }
}
