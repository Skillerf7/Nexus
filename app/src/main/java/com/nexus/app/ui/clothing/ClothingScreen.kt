package com.nexus.app.ui.clothing

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nexus.app.NexusApplication
import com.nexus.core.result.NexusResult
import com.nexus.database.entity.ClothingItemEntity
import com.nexus.lifecontext.clothing.ClothingCategory
import com.nexus.lifecontext.clothing.ClothingWithImages
import com.nexus.lifecontext.clothing.Trait
import com.nexus.lifecontext.vision.ClothingSuggester
import com.nexus.lifecontext.vision.ImageAnalysis
import kotlinx.coroutines.launch

private sealed interface Editor {
    data class New(val imagePath: String, val analysis: ImageAnalysis?) : Editor
    data class Edit(val item: ClothingItemEntity) : Editor
}

/** Persönlicher Kleiderschrank: Fotos werden lokal gespeichert und lokal analysiert. */
@Composable
fun ClothingScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as NexusApplication
    val scope = rememberCoroutineScope()
    val items by app.clothingRepository.observeAll().collectAsState(initial = emptyList())

    var editor by remember { mutableStateOf<Editor?>(null) }
    var deleteTarget by remember { mutableStateOf<ClothingWithImages?>(null) }
    var retakeTarget by remember { mutableStateOf<ClothingWithImages?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val addPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            when (val r = app.imageStore.importFromUri(uri)) {
                is NexusResult.Success -> {
                    val analysis = app.imageAnalyzer.analyze(r.data).getOrNull()
                    editor = Editor.New(r.data, analysis)
                }
                is NexusResult.Error -> message = r.message
                NexusResult.Loading -> Unit
            }
            busy = false
        }
    }

    val retakePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val target = retakeTarget
        retakeTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            when (val r = app.imageStore.importFromUri(uri)) {
                is NexusResult.Success -> {
                    val analysis = app.imageAnalyzer.analyze(r.data).getOrNull()
                    when (val saved = app.clothingRepository.addImage(target.item.id, r.data, analysis)) {
                        is NexusResult.Error -> message = saved.message
                        else -> message = "Neues Foto für „${target.item.name}“ gespeichert."
                    }
                }
                is NexusResult.Error -> message = r.message
                NexusResult.Loading -> Unit
            }
            busy = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Kleiderschrank", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            "Fotos bleiben auf diesem Gerät und werden nirgendwohin übertragen. Erkennung läuft lokal.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { addPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !busy
            ) { Text("Foto hinzufügen") }
            Button(
                onClick = { editor = Editor.Edit(ClothingItemEntity(name = "", category = "", description = "", createdAt = 0, updatedAt = 0)) },
                enabled = !busy
            ) { Text("Ohne Foto") }
        }
        if (busy) Text("Bild wird verarbeitet…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.padding(top = 6.dp)) }
        Spacer(Modifier.height(12.dp))

        if (items.isEmpty()) {
            Text("Noch keine Kleidungsstücke. Füge dein erstes mit einem Foto hinzu.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.item.id }) { entry ->
                ClothingCard(
                    entry,
                    onEdit = { editor = Editor.Edit(entry.item) },
                    onRetake = {
                        retakeTarget = entry
                        retakePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onDelete = { deleteTarget = entry }
                )
            }
        }
    }

    when (val e = editor) {
        is Editor.New -> {
            val suggestion = e.analysis?.let { ClothingSuggester.suggest(it.labels) }
            ClothingEditDialog(
                title = "Kleidungsstück hinzufügen",
                initial = null,
                suggestedCategory = suggestion?.category,
                hint = e.analysis?.toGermanText()
                    ?.let { "$it\nDie Kategorie ist nur ein Vorschlag. Wärme und Wind-/Wasserdichtigkeit kann ich aus dem Foto nicht bestimmen – bitte selbst angeben." },
                onDismiss = {
                    app.imageStore.delete(e.imagePath)
                    editor = null
                },
                onSave = { form ->
                    scope.launch {
                        val r = app.clothingRepository.add(
                            name = form.name, category = form.category,
                            description = e.analysis?.let { "Farben: ${it.colors.joinToString { c -> c.name }}" }.orEmpty(),
                            material = form.material, warmth = form.warmth, windproof = form.windproof,
                            waterproof = form.waterproof, notes = form.notes, imagePath = e.imagePath, analysis = e.analysis
                        )
                        message = if (r is NexusResult.Error) r.message else "„${form.name}“ gespeichert."
                        editor = null
                    }
                }
            )
        }
        is Editor.Edit -> {
            val creating = e.item.id == 0L
            ClothingEditDialog(
                title = if (creating) "Kleidungsstück ohne Foto" else "Bearbeiten",
                initial = if (creating) null else e.item,
                suggestedCategory = null,
                hint = null,
                onDismiss = { editor = null },
                onSave = { form ->
                    scope.launch {
                        val r = if (creating) {
                            app.clothingRepository.add(
                                name = form.name, category = form.category, material = form.material, warmth = form.warmth,
                                windproof = form.windproof, waterproof = form.waterproof, notes = form.notes
                            )
                        } else {
                            app.clothingRepository.update(
                                e.item.copy(
                                    name = form.name, category = form.category.name, material = form.material.ifBlank { null },
                                    warmth = form.warmth, windproof = form.windproof.name, waterproof = form.waterproof.name, notes = form.notes
                                )
                            )
                        }
                        message = if (r is NexusResult.Error) r.message else "Gespeichert."
                        editor = null
                    }
                }
            )
        }
        null -> Unit
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("„${target.item.name}“ löschen?") },
            text = { Text("Das Stück und seine Fotos werden dauerhaft vom Gerät gelöscht.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val r = app.clothingRepository.delete(target.item.id)
                        message = if (r is NexusResult.Error) r.message else "Gelöscht."
                        deleteTarget = null
                    }
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Abbrechen") } }
        )
    }
}

@Composable
private fun ClothingCard(entry: ClothingWithImages, onEdit: () -> Unit, onRetake: () -> Unit, onDelete: () -> Unit) {
    val item = entry.item
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumbnail(entry.primaryImage?.path)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    Text(entry.categoryEnum.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Wärme: ${if (item.warmth in 1..5) "${item.warmth}/5" else "unbekannt"} · " +
                            "winddicht: ${trait(item.windproof)} · wasserdicht: ${trait(item.waterproof)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    entry.primaryImage?.dominantColors?.takeIf { it.isNotBlank() }?.let {
                        Text("Farben (aus Foto): $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onEdit) { Text("Bearbeiten") }
                TextButton(onClick = onRetake) { Text("Neues Foto") }
                TextButton(onClick = onDelete) { Text("Löschen") }
            }
        }
    }
}

private fun trait(stored: String) = when (Trait.fromStored(stored)) {
    Trait.YES -> "ja"
    Trait.NO -> "nein"
    Trait.UNKNOWN -> "unbekannt"
}

@Composable
fun Thumbnail(path: String?, size: Int = 72) {
    val app = LocalContext.current.applicationContext as NexusApplication
    val bitmap by produceState<Bitmap?>(initialValue = null, path) {
        value = if (path == null) null else app.imageStore.loadBitmap(path, 256)
    }
    Box(Modifier.size(size.dp)) {
        bitmap?.let {
            Image(it.asImageBitmap(), contentDescription = "Foto", contentScale = ContentScale.Crop, modifier = Modifier.size(size.dp))
        }
    }
}
