package com.nexus.app.ui.clothing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexus.database.entity.ClothingItemEntity
import com.nexus.lifecontext.clothing.ClothingCategory
import com.nexus.lifecontext.clothing.Trait

data class ClothingForm(
    val name: String,
    val category: ClothingCategory,
    val material: String,
    val warmth: Int,
    val windproof: Trait,
    val waterproof: Trait,
    val notes: String
)

/**
 * Formular zum Anlegen/Bearbeiten. Wärme, Wind- und Wasserdichtigkeit sind Angaben des Benutzers
 * („unbekannt“ ist eine gültige Antwort) – sie werden nie aus dem Foto geraten.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClothingEditDialog(
    title: String,
    initial: ClothingItemEntity?,
    suggestedCategory: ClothingCategory?,
    hint: String?,
    onDismiss: () -> Unit,
    onSave: (ClothingForm) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var category by remember {
        mutableStateOf(ClothingCategory.fromText(initial?.category) ?: suggestedCategory)
    }
    var material by remember { mutableStateOf(initial?.material.orEmpty()) }
    var warmth by remember { mutableStateOf(initial?.warmth ?: 0) }
    var windproof by remember { mutableStateOf(Trait.fromStored(initial?.windproof ?: "UNKNOWN")) }
    var waterproof by remember { mutableStateOf(Trait.fromStored(initial?.waterproof ?: "UNKNOWN")) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (hint != null) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Kategorie", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ClothingCategory.entries.forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c.label) })
                    }
                }
                OutlinedTextField(
                    material, { material = it }, label = { Text("Material laut Etikett (optional)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text("Wärme (0 = unbekannt, 1 = leicht … 5 = sehr warm)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..5).forEach { w ->
                        FilterChip(selected = warmth == w, onClick = { warmth = w }, label = { Text(if (w == 0) "?" else w.toString()) })
                    }
                }
                TraitRow("Winddicht", windproof) { windproof = it }
                TraitRow("Wasserdicht", waterproof) { waterproof = it }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notizen (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { category?.let { onSave(ClothingForm(name.trim(), it, material.trim(), warmth, windproof, waterproof, notes.trim())) } },
                enabled = name.isNotBlank() && category != null
            ) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TraitRow(label: String, value: Trait, onChange: (Trait) -> Unit) {
    Column(modifier = Modifier.padding(top = 2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(value == Trait.UNKNOWN, { onChange(Trait.UNKNOWN) }, label = { Text("unbekannt") })
            FilterChip(value == Trait.YES, { onChange(Trait.YES) }, label = { Text("ja") })
            FilterChip(value == Trait.NO, { onChange(Trait.NO) }, label = { Text("nein") })
        }
    }
}
