package com.tbirdind.dekt.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckCard
import com.tbirdind.dekt.core.DeckExport
import com.tbirdind.dekt.core.DeckFormat
import com.tbirdind.dekt.core.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DeckScreen(model: AppModel, deck: Deck, back: () -> Unit, openForm: () -> Unit) {
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var fixing by remember { mutableStateOf<DeckCard?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) model.startScan(listOf(sharedFile(context, "camera.jpg").second))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { model.startScan(it) }

    Screen(
        title = deck.name,
        back = back,
        actions = { IconButton(onClick = { renaming = true }) { Icon(Icons.Filled.Edit, contentDescription = "Rename deck") } },
        bottom = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = { exporting = true }, enabled = deck.cards.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Export list") }
                Button(onClick = openForm, enabled = deck.cards.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Fill out form") }
            }
        }
    ) { inner ->
        LazyColumn(Modifier.fillMaxSize().padding(inner), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        try {
                            camera.launch(sharedFile(context, "camera.jpg").second)
                        } catch (e: android.content.ActivityNotFoundException) {
                            toast(context, "No camera app was found on this phone.")
                        }
                    }) { Text("Take photo") }
                    Button(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Choose photos") }
                    OutlinedButton(onClick = { adding = true }) { Text("Type a name") }
                }
            }
            if (deck.cards.isEmpty()) item {
                Text(
                    "Lay cards flat in good light with every name showing. Overlapping rows and binder pages work too.",
                    Modifier.padding(vertical = 24.dp), style = MaterialTheme.typography.bodyLarge
                )
            } else {
                items(deck.problems()) { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
            }
            Section.entries.forEach { section ->
                val cards = deck.inSection(section)
                if (cards.isNotEmpty()) {
                    item(key = section.name) {
                        Text(
                            "${section.label} (${deck.count(section)})", Modifier.padding(top = 20.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary
                        )
                    }
                    items(cards, key = { section.name + "/" + it.name }) { card ->
                        CardRow(deck, card, onQuantity = { model.update(deck.setQuantity(card, it)) }, onMove = { model.update(deck.move(card, it)) }, onFix = { fixing = card })
                    }
                }
            }
        }
    }

    if (adding) CardPicker("Add a card", model.index, onDismiss = { adding = false }) { name ->
        adding = false
        model.update(deck.add(name, 1, Section.MAIN))
    }
    fixing?.let { card ->
        CardPicker("Change card", model.index, card.name, onDismiss = { fixing = null }) { name -> fixing = null; model.update(deck.rename(card, name)) }
    }
    if (renaming) RenameDialog(deck.name, { renaming = false }) { renaming = false; model.update(deck.copy(name = it)) }
    if (exporting) ExportDialog(deck) { exporting = false }
}

@Composable
private fun CardRow(deck: Deck, card: DeckCard, onQuantity: (Int) -> Unit, onMove: (Section) -> Unit, onFix: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(card.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Stepper(card.quantity, card.name, onQuantity)
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${card.name}") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Section.entries.filter { it != card.section && (it != Section.COMMANDER || deck.format == DeckFormat.COMMANDER) }.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(if (s == Section.COMMANDER) "Make commander" else "Move to ${s.label.lowercase()}") },
                        onClick = { menu = false; onMove(s) }
                    )
                }
                DropdownMenuItem(text = { Text("Change card") }, onClick = { menu = false; onFix() })
                DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; onQuantity(0) })
            }
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename deck") },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Deck name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ExportDialog(deck: Deck, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf("") }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(pending.toByteArray()) } }.isSuccess
            }
            toast(context, if (saved) "Decklist saved" else "Couldn't save the decklist there.")
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export decklist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Copy the list, then paste it into the site's import box.")
                listOf(
                    Triple("Moxfield", "https://moxfield.com", DeckExport.moxfield(deck)),
                    Triple("Archidekt", "https://archidekt.com", DeckExport.archidekt(deck))
                ).forEach { (site, url, list) ->
                    Text(site, style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            copyText(context, "$site decklist", list)
                            openOutside(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }) { Text("Copy and open") }
                        OutlinedButton(onClick = { pending = list; saver.launch(DeckExport.fileName(deck, "${site.lowercase()}.txt")) }) { Text("Save file") }
                        TextButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, list)
                            openOutside(context, Intent.createChooser(send, "Share decklist"))
                        }) { Text("Share") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}
