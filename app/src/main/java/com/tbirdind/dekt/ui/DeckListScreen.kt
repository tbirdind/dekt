package com.tbirdind.dekt.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckFormat

@Composable
fun DeckListScreen(model: AppModel, openDeck: (String) -> Unit, settings: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Deck?>(null) }

    Screen(
        title = "Dekt",
        actions = { IconButton(onClick = settings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") } },
        fab = {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New deck") }
            )
        }
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            model.indexError?.let { message ->
                item {
                    Column {
                        Text(message, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { model.loadCards() }) { Text("Try again") }
                    }
                }
            }
            if (model.decks.isEmpty()) item {
                Text("Make a deck, then scan your cards into it.", Modifier.padding(top = 24.dp), style = MaterialTheme.typography.bodyLarge)
            }
            items(model.decks.reversed(), key = { it.id }) { deck ->
                Card(Modifier.fillMaxWidth().clickable { openDeck(deck.id) }) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(deck.name, style = MaterialTheme.typography.titleMedium)
                            Text("${deck.format.label}, ${deck.cards.sumOf { it.quantity }} cards", style = MaterialTheme.typography.bodyMedium)
                        }
                        IconButton(onClick = { deleting = deck }) { Icon(Icons.Filled.Delete, contentDescription = "Delete ${deck.name}") }
                    }
                }
            }
        }
    }

    if (creating) NewDeckDialog({ creating = false }) { name, format -> creating = false; openDeck(model.newDeck(name, format)) }
    deleting?.let { deck ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${deck.name}?") },
            text = { Text("This can't be undone.") },
            confirmButton = { TextButton(onClick = { model.delete(deck.id); deleting = null }) { Text("Delete deck") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun NewDeckDialog(onDismiss: () -> Unit, onCreate: (String, DeckFormat) -> Unit) {
    var name by remember { mutableStateOf("") }
    var format by remember { mutableStateOf(DeckFormat.SIXTY) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New deck") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Deck name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DeckFormat.entries.forEach { f -> FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) }) }
            }
        },
        confirmButton = { Button(onClick = { onCreate(name, format) }) { Text("Create deck") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
