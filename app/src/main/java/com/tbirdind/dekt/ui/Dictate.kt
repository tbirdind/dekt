package com.tbirdind.dekt.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.tbirdind.dekt.R
import com.tbirdind.dekt.core.Dictation

/** A one-line text box you can type in or talk to. Speaking replaces what's there; canceling changes nothing. */
@Composable
fun SpokenField(
    label: String, value: String, tidy: (List<String>) -> String = Dictation::title, language: String? = null,
    extra: (@Composable () -> Unit)? = null, onChange: (String) -> Unit
) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                extra?.invoke()
                MicButton(label, language) { heard -> tidy(heard).takeIf { it.isNotEmpty() }?.let(onChange) }
            }
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth()
    )
}

/** Opens the phone's own voice typing window, so Dekt needs no microphone permission and never handles the audio. */
@Composable
private fun MicButton(label: String, language: String?, onHeard: (List<String>) -> Unit) {
    val context = LocalContext.current
    val listen = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.let(onHeard)
        }
    }
    IconButton(onClick = {
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 10)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, label)
        if (language != null) ask.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        try {
            listen.launch(ask)
        } catch (e: ActivityNotFoundException) {
            toast(context, "This phone has no voice typing. Turning on the Google app usually adds it.")
        }
    }) { Icon(painterResource(R.drawable.ic_mic), contentDescription = "Speak ${label.lowercase()}") }
}
