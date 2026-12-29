package com.tbirdind.dekt.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckExport
import com.tbirdind.dekt.core.MtgoCard
import com.tbirdind.dekt.data.Scryfall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportDialog(deck: Deck, onCreate: (DeckSite) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var leftOut by remember { mutableStateOf(emptyList<String>()) }
    var known by remember { mutableStateOf<Map<String, MtgoCard>?>(null) }

    fun write(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(pending.toByteArray()) } }.isSuccess
            }
            toast(context, if (saved) "Decklist saved" else "Couldn't save the decklist there.")
        }
    }
    val saveText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { write(it) }
    // Android would add ".txt" to a .dek file if it were labeled as text.
    val saveDek = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { write(it) }

    /** Looks up Magic Online's card numbers once, then hands them to [use]. */
    fun withMtgo(use: (Map<String, MtgoCard>) -> Unit) {
        known?.let { use(it); return }
        busy = true
        error = null
        scope.launch {
            try {
                val cards = Scryfall.mtgoCards(deck.cards.map { it.name })
                known = cards
                use(cards)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Couldn't look up the Magic Online cards. Check your internet and try again."
            } finally {
                busy = false
            }
        }
    }

    fun dek(use: (String) -> Unit) = withMtgo { cards ->
        leftOut = DeckExport.notOnMtgo(deck, cards)
        if (leftOut.size == deck.cards.map { it.name }.distinct().size) error = "None of these cards are on Magic Online, so there's nothing to export."
        else use(DeckExport.mtgoDek(deck, cards))
    }

    /** Only two-part names need a lookup, so most lists work without internet. */
    fun mtgoText(use: (String) -> Unit) =
        if (deck.cards.none { " // " in it.name }) use(DeckExport.mtgoText(deck, emptyMap())) else withMtgo { use(DeckExport.mtgoText(deck, it)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export decklist") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeckSite.entries.forEach { site ->
                    val list = site.list(deck)
                    Heading(
                        site.label,
                        if (site == DeckSite.MELEE) "Create fills in Melee's form for you. Copy list gives you the layout Melee's Text Editor takes, ready to paste."
                        else "Create opens the site in Dekt and fills in the new deck form for you."
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onCreate(site) }) { Text("Create on ${site.label}") }
                        OutlinedButton(onClick = { copyText(context, "${site.label} decklist", list); toast(context, "${site.label} decklist copied") }) { Text("Copy list") }
                        TextButton(onClick = { pending = list; saveText.launch(DeckExport.fileName(deck, "${site.host.substringBefore('.')}.txt")) }) { Text("Save") }
                        TextButton(onClick = { shareText(context, list) }) { Text("Share") }
                    }
                }

                val dekName = DeckExport.fileName(deck, "mtgo.dek")
                Heading("Magic Online .dek", "Needs internet to look up Magic Online's card numbers.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = { dek { pending = it; saveDek.launch(dekName) } }) { Text("Save") }
                    TextButton(enabled = !busy, onClick = { dek { shareFile(context, dekName, it, "application/octet-stream") } }) { Text("Share") }
                }
                if (leftOut.isNotEmpty()) Text(
                    "Not on Magic Online, so left out of the .dek file: ${leftOut.joinToString("; ")}.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium
                )

                val mtgoName = DeckExport.fileName(deck, "mtgo.txt")
                Heading("Magic Online .txt", "The same deck as text. Magic Online finds the cards by name.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = !busy, onClick = { mtgoText { pending = it; saveText.launch(mtgoName) } }) { Text("Save") }
                    TextButton(enabled = !busy, onClick = { mtgoText { shareFile(context, mtgoName, it, "text/plain") } }) { Text("Share") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

                val plain = DeckExport.plainText(deck)
                val plainName = DeckExport.fileName(deck, "decklist.txt")
                Heading("Plain .txt", "Easy to read, with a heading for each part of the deck.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pending = plain; saveText.launch(plainName) }) { Text("Save") }
                    TextButton(onClick = { shareFile(context, plainName, plain, "text/plain") }) { Text("Share") }
                    TextButton(onClick = { copyText(context, "Decklist", plain); toast(context, "Decklist copied") }) { Text("Copy") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun Heading(title: String, note: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(note, style = MaterialTheme.typography.bodySmall)
    }
}

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    openOutside(context, Intent.createChooser(send, "Share decklist"))
}

private fun shareFile(context: Context, name: String, text: String, type: String) {
    val (file, uri) = sharedFile(context, name)
    file.writeText(text)
    val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    openOutside(context, Intent.createChooser(send, "Share decklist"))
}
