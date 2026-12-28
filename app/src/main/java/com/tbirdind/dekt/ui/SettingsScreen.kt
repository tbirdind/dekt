package com.tbirdind.dekt.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
fun SettingsScreen(model: AppModel, back: () -> Unit) {
    var key by remember { mutableStateOf(model.apiKey) }
    var aiModel by remember { mutableStateOf(model.aiModel) }
    Screen(title = "Settings", back = back) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Card list", style = MaterialTheme.typography.titleMedium)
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
            Text("AI backup", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
            Text(
                "Scanning works on the phone for free. For hard photos, add a Claude API key and a \"Read with AI\" button appears after each scan. " +
                    "Tapping it sends that photo to Anthropic and is billed to your key."
            )
            OutlinedTextField(
                key, { key = it }, label = { Text("Claude API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(aiModel, { aiModel = it }, label = { Text("AI model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = { model.saveSettings(key, aiModel); back() }) { Text("Save settings") }
            Text(
                "Card names come from Scryfall. Dekt is unofficial fan content and is not approved by or affiliated with Wizards of the Coast, Scryfall, Moxfield or Archidekt.",
                Modifier.padding(top = 24.dp), style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
