package com.tbirdind.dekt.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckExport
import com.tbirdind.dekt.core.DeckFormat
import com.tbirdind.dekt.core.PlayerInfo
import com.tbirdind.dekt.form.FormPdf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun FormScreen(model: AppModel, deck: Deck, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var info by remember(deck.id) { mutableStateOf(deck.info.filledFrom(model.player)) }
    val filled = deck.copy(info = info)
    val official = model.officialSheet && deck.format == DeckFormat.SIXTY
    val fileName = DeckExport.fileName(deck, "registration")

    fun change(next: PlayerInfo) { 
        // Only a change to your own details is worth remembering, not opening a deck made for someone else.
        if (next.reusable() != info.reusable()) model.savePlayer(next)
        info = next
        model.update(deck.copy(info = next))
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(FormPdf.bytes(context, filled, official)) } }.isSuccess
            }
            toast(context, if (saved) "PDF saved" else "Couldn't save the PDF there.")
        }
    }
    val pages by produceState(emptyList<ImageBitmap>(), filled, official) {
        delay(300)
        value = withContext(Dispatchers.Default) { FormPdf.preview(context, filled, official).map { it.asImageBitmap() } }
    }

    Screen(
        title = "Registration form",
        back = back,
        actions = {
            IconButton(onClick = {
                scope.launch {
                    val (file, uri) = sharedFile(context, "$fileName.pdf")
                    withContext(Dispatchers.IO) { file.writeBytes(FormPdf.bytes(context, filled, official)) }
                    val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    send.clipData = android.content.ClipData.newRawUri(null, uri)
                    openOutside(context, Intent.createChooser(send, "Share form"))
                }
            }) { Icon(Icons.Filled.Share, contentDescription = "Share PDF") }
        },
        bottom = {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = { FormPdf.print(context, filled, official, fileName) }, modifier = Modifier.weight(1f)) { Text("Print") }
                Button(onClick = { saver.launch("$fileName.pdf") }, modifier = Modifier.weight(1f)) { Text("Save PDF") }
            }
        }
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            deck.problems().forEach { Text(it, color = MaterialTheme.colorScheme.error) }
            if (deck.format == DeckFormat.SIXTY) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = official, onClick = { model.useOfficialSheet(true) }, label = { Text("Official sheet") })
                FilterChip(selected = !official, onClick = { model.useOfficialSheet(false) }, label = { Text("Dekt layout") })
            }
            Text("Dekt remembers your name, player ID and deck designer for your other decks.", style = MaterialTheme.typography.bodySmall)
            Field("First name", info.firstName) { change(info.copy(firstName = it)) }
            Field("Last name", info.lastName) { change(info.copy(lastName = it)) }
            if (!official) Field("Player ID (if your event asks for one)", info.playerId) { change(info.copy(playerId = it)) }
            Field("Event", info.event) { change(info.copy(event = it)) }
            Field("Location", info.location) { change(info.copy(location = it)) }
            Field("Date", info.date, trailing = {
                TextButton(onClick = { change(info.copy(date = LocalDate.now().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))) }) { Text("Today") }
            }) { change(info.copy(date = it)) }
            Field("Deck designer", info.designer) { change(info.copy(designer = it)) }
            pages.forEachIndexed { i, page ->
                Image(
                    page, contentDescription = "Form preview, page ${i + 1}", contentScale = ContentScale.FillWidth,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, trailing: (@Composable () -> Unit)? = null, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth()
    )
}
