package com.tbirdind.dekt.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tbirdind.dekt.AppModel
import com.tbirdind.dekt.AppUpdate
import com.tbirdind.dekt.data.Updater

/** Checks GitHub for a newer Dekt, downloads it, and hands it to Android's installer. */
@Composable
fun UpdateSection(model: AppModel) {
    val context = LocalContext.current
    val state = model.appUpdate
    LaunchedEffect(state) {
        if (state is AppUpdate.Ready && !state.offered) { model.installerOpened(); openInstaller(context) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("App updates", style = MaterialTheme.typography.titleMedium)
        Text("You have Dekt ${model.appVersion}.")
        when (state) {
            AppUpdate.Idle, AppUpdate.Checking -> Unit
            AppUpdate.Latest -> Text("That's the newest version.")
            is AppUpdate.Failed -> Text(state.message, color = MaterialTheme.colorScheme.error)
            is AppUpdate.Available -> {
                Text("Dekt ${state.release.version} is out (${state.release.size / 1_000_000} MB).", style = MaterialTheme.typography.titleSmall)
                if (state.release.notes.isNotEmpty()) Text(state.release.notes, style = MaterialTheme.typography.bodyMedium)
            }
            is AppUpdate.Downloading -> {
                Text("Downloading Dekt ${state.release.version}: ${(state.progress * 100).toInt()}%")
                LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
            }
            is AppUpdate.Ready -> Text(
                "Dekt ${state.release.version} is downloaded. Tap Update in Android's window. " +
                    "The first time, Android asks you to allow installs from Dekt. Your decks stay put."
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state) {
                is AppUpdate.Available -> Button(onClick = { model.downloadUpdate(state.release) }) { Text("Download and install") }
                is AppUpdate.Ready -> Button(onClick = { openInstaller(context) }) { Text("Install") }
                is AppUpdate.Downloading -> OutlinedButton(onClick = { model.cancelUpdate() }) { Text("Cancel") }
                else -> OutlinedButton(onClick = { model.checkForUpdate() }, enabled = state != AppUpdate.Checking) {
                    Text(if (state == AppUpdate.Checking) "Checking…" else "Check for updates")
                }
            }
            TextButton(onClick = { openOutside(context, Intent(Intent.ACTION_VIEW, Uri.parse(Updater.RELEASES_PAGE))) }) { Text("Open releases page") }
        }
        SwitchRow("Check every week", "Looks for a new version when you open Dekt, and asks before updating.", model.weeklyUpdateCheck) {
            model.changeWeeklyUpdateCheck(it)
        }
    }
}

/** Asks about a new version the weekly check found. */
@Composable
fun UpdateOffer(model: AppModel, onUpdate: () -> Unit) {
    val release = model.updateOffer ?: return
    AlertDialog(
        onDismissRequest = { model.dismissUpdateOffer() },
        title = { Text("Dekt ${release.version} is out") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (release.notes.isNotEmpty()) Text(release.notes)
                Text("It's a ${release.size / 1_000_000} MB download. Your decks stay put.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button(onClick = { model.downloadUpdate(release); onUpdate() }) { Text("Update") } },
        dismissButton = { TextButton(onClick = { model.dismissUpdateOffer() }) { Text("Not now") } }
    )
}

private fun openInstaller(context: Context) {
    val (file, uri) = sharedFile(context, Updater.FILE_NAME)
    if (!file.exists()) { toast(context, "Android cleared the download. Check for updates again."); return }
    openOutside(
        context,
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
}
