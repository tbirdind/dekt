package com.tbirdind.dekt.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.R

/** What to do after hearing something. */
enum class Next { LISTEN, STOP }

/**
 * One microphone for a whole form. It keeps listening, one stretch of speech at a time,
 * until [onHeard] says to stop or the person closes the window.
 */
@Composable
fun SpeakForm(example: String, onHeard: (List<String>) -> Next) {
    var again by remember { mutableIntStateOf(0) }
    val listen = rememberListener("$example. Say done to finish.", null) { if (onHeard(it) == Next.LISTEN) again++ }
    LaunchedEffect(again) { if (again > 0) listen() }
    Column {
        FilledTonalButton(onClick = listen) {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null)
            Text("Speak to fill in", Modifier.padding(start = 8.dp))
        }
        Text("Say each box's name, then what goes in it: \"$example.\" Say \"done\" to finish.", style = MaterialTheme.typography.bodySmall)
    }
}

/** A single search box with its own microphone. Speaking replaces what's there; canceling changes nothing. */
@Composable
fun SpokenField(label: String, value: String, tidy: (List<String>) -> String, language: String, onChange: (String) -> Unit) {
    val listen = rememberListener(label, language) { heard -> tidy(heard).takeIf { it.isNotEmpty() }?.let(onChange) }
    TextBox(label, value, { IconButton(onClick = listen) { Icon(painterResource(R.drawable.ic_mic), contentDescription = "Speak ${label.lowercase()}") } }, onChange)
}

@Composable
fun TextBox(label: String, value: String, trailing: (@Composable () -> Unit)? = null, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, trailingIcon = trailing,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth()
    )
}

/** Opens the phone's own voice typing window, so Dekt needs no microphone permission and never handles the audio. */
@Composable
private fun rememberListener(prompt: String, language: String?, onHeard: (List<String>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.let(onHeard)
        }
    }
    return {
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            // A request to wait longer before deciding the person has stopped. Some phones ignore it.
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        if (language != null) ask.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        try {
            launcher.launch(ask)
        } catch (e: ActivityNotFoundException) {
            toast(context, "This phone has no voice typing. Turning on the Google app usually adds it.")
        }
    }
}
