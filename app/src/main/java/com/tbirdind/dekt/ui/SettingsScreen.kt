package com.tbirdind.dekt.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.scan.AiProvider
import com.tbirdind.dekt.scan.AiScanner
import com.tbirdind.dekt.scan.AiSettings
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import kotlinx.coroutines.CancellationException

@Composable
fun SettingsScreen(model: AppModel, back: () -> Unit) {
    Screen(title = "Settings", back = back) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            UpdateSection(model)
            Text("Card list", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
            Text(
                model.cardList?.let {
                    val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it.updatedAt))
                    "${NumberFormat.getIntegerInstance().format(it.count)} cards saved. Last updated $date."
                } ?: "No card list saved yet."
            )
            Text("Dekt checks for new cards about once a week. Update now if a new set just came out.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { model.updateCards() }, enabled = !model.updatingCards) {
                Text(if (model.updatingCards) "Updating…" else "Update card list")
            }
            model.cardUpdateResult?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            DeckSection(model)
            Text("AI backup", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
            AiSection(model)
            Text(
                "Card names come from Scryfall. Dekt is unofficial fan content and is not approved by or affiliated with Wizards of the Coast, Scryfall, Moxfield, Archidekt or Melee.",
                Modifier.padding(top = 24.dp), style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun DeckSection(model: AppModel) {
    val context = LocalContext.current
    val saved = model.deckDefaults
    Text("New decks", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
    SwitchRow(
        "Remember format", if (saved.rememberFormat) saved.play?.let { "New decks are ${it.label}." } ?: "Saves the next one you choose." else "Dekt asks every time.",
        saved.rememberFormat
    ) { model.rememberFormat(it) }
    SwitchRow(
        "Remember visibility",
        if (saved.rememberVisibility) saved.visibility?.let { "New decks are ${it.label.lowercase()}." } ?: "Saves the next one you choose." else "Dekt asks every time.",
        saved.rememberVisibility
    ) { model.rememberVisibility(it) }
    Text("Moxfield, Archidekt and Melee", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
    Text("You sign in on the sites themselves and stay signed in on this phone. Dekt never sees or saves your passwords.")
    OutlinedButton(onClick = { DeckSite.signOut(); toast(context, "Signed out of all three sites") }) { Text("Sign out of all sites") }
}

@Composable
private fun AiSection(model: AppModel) {
    val context = LocalContext.current
    val ai = model.ai
    var choosing by remember { mutableStateOf(false) }

    Text(
        "Scanning works on the phone for free. For hard photos, pick an AI service and add your own API key. " +
            "A \"Read with ${ai.provider.label}\" button then appears after each scan. " +
            "Tapping it sends that photo to ${ai.provider.company}, and they may charge your account."
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AiProvider.entries.forEach { p ->
            FilterChip(selected = ai.provider == p, onClick = { model.chooseProvider(p) }, label = { Text(p.label) })
        }
    }
    if (ai.provider == AiProvider.OPENROUTER) Text("One OpenRouter key works with models from many companies.")
    OutlinedTextField(
        ai.key, { model.editAi(key = it) }, label = { Text("${ai.provider.company} API key") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        ai.model, { model.editAi(model = it) }, label = { Text("Model") }, placeholder = { Text(ai.provider.defaultModel) },
        supportingText = { Text("Leave blank to use ${ai.provider.defaultModel}.") }, singleLine = true, modifier = Modifier.fillMaxWidth()
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { choosing = true }, enabled = ai.ready) { Text("Choose a model") }
        TextButton(onClick = { openOutside(context, Intent(Intent.ACTION_VIEW, Uri.parse(ai.provider.keyPage))) }) { Text("Get an API key") }
    }
    SwitchRow("Warn before using AI", "Ask each time before a photo is sent to an AI service.", model.warnBeforeAi) { model.changeAiWarning(it) }
    if (choosing) ModelPicker(ai, onDismiss = { choosing = false }) { choosing = false; model.editAi(model = it) }
}

@Composable
private fun ModelPicker(ai: AiSettings, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var models by remember { mutableStateOf<List<String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    LaunchedEffect(ai) {
        try {
            models = AiScanner.models(ai)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't get the model list."
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${ai.provider.label} models") },
        text = {
            Column {
                val all = models
                when {
                    error != null -> Text(error ?: "", color = MaterialTheme.colorScheme.error)
                    all == null -> Text("Getting the list…")
                    else -> {
                        Text("Pick one that can read images.")
                        OutlinedTextField(search, { search = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        LazyColumn(Modifier.heightIn(max = 320.dp)) {
                            items(all.filter { it.contains(search.trim(), ignoreCase = true) }) { id ->
                                Text(id, Modifier.fillMaxWidth().clickable { onPick(id) }.padding(vertical = 14.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
