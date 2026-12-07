package com.geotagcamera.geotagginglocationonphoto.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
fun InputFormSheet(
    photoPath: String,
    lat: Double,
    lng: Double,
    sessionId: Long?,
    onDismiss: () -> Unit,
    onSave: (TagEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val photoFile = remember { File(photoPath) }

    var namaTiang by remember { mutableStateOf("") }
    var jenisTiang by remember { mutableStateOf("") }
    var segmenTiang by remember { mutableStateOf("") }
    var keterangan by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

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

            Button(
                onClick = {
                    val tag = TagEntity(
                        sessionId = sessionId,
                        photoPath = photoPath,
                        latitude = lat,
                        longitude = lng,
                        timestampEpochMs = System.currentTimeMillis(),
                        note = note.ifBlank { null },
                        namaTiang = namaTiang.ifBlank { null },
                        jenisTiang = jenisTiang.ifBlank { null },
                        segmenTiang = segmenTiang.ifBlank { null },
                        keterangan = keterangan.ifBlank { null }
                    )
                    onSave(tag)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(text = "Simpan Tag")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
