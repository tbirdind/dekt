package com.tbirdind.dekt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckBox
import com.tbirdind.dekt.core.Dictation
import com.tbirdind.dekt.core.PlayFormat
import com.tbirdind.dekt.core.SpokenForms
import com.tbirdind.dekt.core.Visibility

/** Asks the questions a deck site asks. Remembered answers are skipped; the name is always asked. */
@Composable
fun NewDeckDialog(model: AppModel, onDismiss: () -> Unit, onCreate: (String, PlayFormat, Visibility) -> Unit) {
    val saved = model.deckDefaults
    var name by remember { mutableStateOf("") }
    var play by remember { mutableStateOf(saved.play) }
    var visibility by remember { mutableStateOf(saved.visibility ?: Visibility.PRIVATE) }
    var askFormat by remember { mutableStateOf(!saved.rememberFormat || saved.play == null) }
    var askVisibility by remember { mutableStateOf(!saved.rememberVisibility || saved.visibility == null) }

    DetailsDialog("New deck", "Create deck", play != null, onDismiss, { play?.let { onCreate(name, it, visibility) } }) {
        SpeakDeck({ name = it }, { play = it; askFormat = true }, { visibility = it; askVisibility = true })
        TextBox("Deck name", name) { name = it }
        if (askFormat) {
            FormatChips(play) { play = it }
            SwitchRow("Remember format", "Use this format for new decks without asking.", model.deckDefaults.rememberFormat) { model.rememberFormat(it) }
        }
        if (askVisibility) {
            VisibilityChips(visibility) { visibility = it }
            SwitchRow("Remember visibility", "Use this for new decks without asking.", model.deckDefaults.rememberVisibility) { model.rememberVisibility(it) }
        }
        if (!askFormat || !askVisibility) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(listOfNotNull(play?.label.takeIf { !askFormat }, visibility.label.takeIf { !askVisibility }).joinToString(", "), Modifier.weight(1f))
            TextButton(onClick = { askFormat = true; askVisibility = true }) { Text("Change") }
        }
    }
}

@Composable
fun EditDeckDialog(deck: Deck, confirm: String, onDismiss: () -> Unit, onSave: (Deck) -> Unit) {
    var name by remember { mutableStateOf(deck.name) }
    var play by remember { mutableStateOf(deck.play) }
    var visibility by remember { mutableStateOf(deck.visibility) }
    DetailsDialog("Deck details", confirm, name.isNotBlank() && play != null && visibility != null, onDismiss, {
        play?.let { p -> onSave(deck.copy(name = name.trim(), play = p, format = p.shape, visibility = visibility)) }
    }) {
        SpeakDeck({ name = it }, { play = it }, { visibility = it })
        TextBox("Deck name", name) { name = it }
        FormatChips(play) { play = it }
        VisibilityChips(visibility) { visibility = it }
    }
}

/** With no box named, the words are taken as the deck's name. */
@Composable
private fun SpeakDeck(onName: (String) -> Unit, onFormat: (PlayFormat) -> Unit, onVisibility: (Visibility) -> Unit) {
    val context = LocalContext.current
    SpeakForm("Name Izzet Tempo, format Modern, visibility private") { guesses ->
        val heard = SpokenForms.deck.read(guesses)
        heard.values.forEach { (box, said) ->
            when (box) {
                DeckBox.NAME -> onName(Dictation.title(listOf(said)))
                DeckBox.FORMAT -> SpokenForms.format(said)?.let(onFormat) ?: toast(context, "Dekt doesn't know the format \"$said\". Choose one below.")
                DeckBox.VISIBILITY -> SpokenForms.visibility(said)?.let(onVisibility) ?: toast(context, "Say public, unlisted or private.")
            }
        }
        if (heard.values.isEmpty() && heard.unnamed.isNotEmpty()) onName(Dictation.title(listOf(heard.unnamed)))
        if (heard.done || heard.values.isEmpty()) Next.STOP else Next.LISTEN
    }
}

@Composable
private fun DetailsDialog(
    title: String, confirm: String, ready: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit, content: @Composable () -> Unit
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } },
    confirmButton = { Button(onClick = onConfirm, enabled = ready) { Text(confirm) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
)

@Composable
private fun FormatChips(selected: PlayFormat?, onSelect: (PlayFormat) -> Unit) {
    Text(if (selected == null) "Format (choose one)" else "Format", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PlayFormat.entries.forEach { f -> FilterChip(selected = f == selected, onClick = { onSelect(f) }, label = { Text(f.label) }) }
    }
}

@Composable
private fun VisibilityChips(selected: Visibility?, onSelect: (Visibility) -> Unit) {
    Text(if (selected == null) "Who can see it online (choose one)" else "Who can see it online", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Visibility.entries.forEach { v -> FilterChip(selected = v == selected, onClick = { onSelect(v) }, label = { Text(v.label) }) }
    }
}

@Composable
fun SwitchRow(title: String, note: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(note, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = on, onCheckedChange = null)
    }
}
