package com.tbirdind.dekt.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.Scan
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckFormat
import com.tbirdind.dekt.core.Section
import com.tbirdind.dekt.scan.AiSettings
import com.tbirdind.dekt.scan.Photos

@Composable
fun ScanScreen(model: AppModel, deck: Deck, scan: Scan, back: () -> Unit) {
    val context = LocalContext.current
    var section by remember { mutableStateOf(Section.MAIN) }
    var fixing by remember { mutableStateOf<Int?>(null) }
    var warning by remember { mutableStateOf(false) }
    val total = scan.cards.sumOf { it.quantity }

    Screen(
        title = "Check the cards",
        back = back,
        bottom = {
            if (scan.busy == null && total > 0) Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section.entries.filter { it != Section.COMMANDER || deck.format == DeckFormat.COMMANDER }.forEach { s ->
                        FilterChip(selected = section == s, onClick = { section = s }, label = { Text(s.label) })
                    }
                }
                Button(onClick = { model.acceptScan(deck.id, section) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (total == 1) "Add 1 card" else "Add $total cards")
                }
            }
        }
    ) { inner ->
        LazyColumn(Modifier.fillMaxSize().padding(inner), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(scan.photos) { uri ->
                        val thumb by produceState<ImageBitmap?>(null, uri, scan.rotation) {
                            value = runCatching { Photos.load(context, uri, 700, scan.rotation).asImageBitmap() }.getOrNull()
                        }
                        thumb?.let { Image(it, contentDescription = "Scanned photo", modifier = Modifier.height(180.dp)) }
                    }
                }
            }
            if (scan.busy != null) item {
                Column(Modifier.padding(vertical = 24.dp)) {
                    Text(scan.busy, Modifier.padding(bottom = 12.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            } else {
                scan.error?.let { item { Text(it, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error) } }
                if (scan.error == null && scan.cards.isEmpty()) item {
                    Text("No card names found. If the photo is sideways, rotate it. Otherwise try a closer, brighter photo.", Modifier.padding(top = 12.dp))
                }
                item {
                    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { model.rotateScan() }) { Text("Rotate and rescan") }
                        if (model.ai.ready) OutlinedButton(onClick = { if (model.warnBeforeAi) warning = true else model.scanWithAi() }) { Text("Read with ${model.ai.provider.label}") }
                    }
                }
                itemsIndexed(scan.cards) { i, card ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable(onClickLabel = "Change card") { fixing = i }.padding(vertical = 10.dp)) {
                            Text(card.name, style = MaterialTheme.typography.bodyLarge)
                            if (card.needsCheck) Text("Not sure. Tap to change.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Stepper(card.quantity, card.name) { model.editScanned(i, card.copy(quantity = it)) }
                    }
                }
            }
        }
    }

    if (warning) AiWarning(model.ai, scan.photos.size, onDismiss = { warning = false }) { neverAgain ->
        warning = false
        if (neverAgain) model.changeAiWarning(false)
        model.scanWithAi()
    }
    fixing?.let { i ->
        val card = scan.cards.getOrNull(i)
        if (card != null) CardPicker("Change card", model.index, card.name, onDismiss = { fixing = null }) { name ->
            fixing = null
            model.editScanned(i, card.copy(name = name, needsCheck = false))
        }
    }
}

/** Shown before a scan switches from the phone to a paid service. */
@Composable
private fun AiWarning(ai: AiSettings, photos: Int, onDismiss: () -> Unit, onSend: (neverAgain: Boolean) -> Unit) {
    var neverAgain by remember { mutableStateOf(false) }
    val what = if (photos == 1) "this photo" else "$photos photos"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Switch to ${ai.provider.label}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("So far this scan has stayed on your phone for free. Continuing sends $what to ${ai.provider.company} using your API key, and they may charge your account.")
                Row(
                    Modifier.fillMaxWidth().toggleable(neverAgain, role = Role.Checkbox) { neverAgain = it }.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = neverAgain, onCheckedChange = null)
                    Text("Never show this again")
                }
                if (neverAgain) Text("You can turn this warning back on in Settings.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button(onClick = { onSend(neverAgain) }) { Text(if (photos == 1) "Send photo" else "Send photos") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
