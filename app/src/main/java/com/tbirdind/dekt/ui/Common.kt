package com.tbirdind.dekt.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.tbirdind.dekt.core.DeckFormat
import com.tbirdind.dekt.core.Dictation
import com.tbirdind.dekt.core.NameIndex
import com.tbirdind.dekt.core.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun Screen(
    title: String,
    back: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    bottom: @Composable () -> Unit = {},
    fab: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = { actions() }
            )
        },
        bottomBar = bottom,
        floatingActionButton = fab,
        content = content
    )
}

@Composable
fun Stepper(quantity: Int, cardName: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onChange(quantity - 1) }, modifier = Modifier.semantics { contentDescription = "One fewer $cardName" }) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Text("$quantity", Modifier.widthIn(min = 24.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { onChange(quantity + 1) }, modifier = Modifier.semantics { contentDescription = "One more $cardName" }) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** Picks which part of the deck cards go to. */
@Composable
fun SectionChips(format: DeckFormat, selected: Section?, onSelect: (Section) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sectionsFor(format).forEach { s -> FilterChip(selected = selected == s, onClick = { onSelect(s) }, label = { Text(s.label) }) }
    }
}

fun sectionsFor(format: DeckFormat) =
    if (format == DeckFormat.COMMANDER) listOf(Section.MAIN, Section.SIDEBOARD, Section.COMMANDER) else listOf(Section.MAIN, Section.SIDEBOARD)

@Composable
fun CardPicker(title: String, index: NameIndex?, start: String = "", extra: @Composable () -> Unit = {}, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var typed by remember { mutableStateOf(start) }
    var matches by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(typed, index) {
        delay(150)
        matches = if (index == null) emptyList() else withContext(Dispatchers.Default) { index.suggest(typed) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                extra()
                // Card names are matched in English, whatever language the phone is in.
                SpokenField("Card name", typed, tidy = { Dictation.card(it, index) }, language = "en-US") { typed = it }
                if (index == null) Text("The card list hasn't downloaded yet.", Modifier.padding(top = 12.dp))
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(matches) { name ->
                        Text(name, Modifier.fillMaxWidth().clickable { onPick(name) }.padding(vertical = 14.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

fun toast(context: Context, message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

fun copyText(context: Context, label: String, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
}

/** A file other apps can be handed: camera photos and shared PDFs. */
fun sharedFile(context: Context, name: String): Pair<File, Uri> {
    val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, name)
    return file to FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

fun openOutside(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        toast(context, "No app on this phone can open that.")
    }
}
