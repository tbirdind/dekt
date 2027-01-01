package com.tbirdind.dekt

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tbirdind.dekt.ui.DeckListScreen
import com.tbirdind.dekt.ui.DeckScreen
import com.tbirdind.dekt.ui.DeckSite
import com.tbirdind.dekt.ui.FormScreen
import com.tbirdind.dekt.ui.LiveScanScreen
import com.tbirdind.dekt.ui.ScanScreen
import com.tbirdind.dekt.ui.SettingsScreen
import com.tbirdind.dekt.ui.SiteScreen
import com.tbirdind.dekt.ui.UpdateOffer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { AppTheme { Surface(color = MaterialTheme.colorScheme.background) { App() } } }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(primary = Color(0xFF8FC7B8))
        else -> lightColorScheme(primary = Color(0xFF1F4D45))
    }
    MaterialTheme(colorScheme = colors, content = content)
}

/** Which screen is open survives Android closing the app while the camera is in front. */
@Composable
private fun App(model: AppModel = viewModel()) {
    var screen by rememberSaveable { mutableStateOf("decks") }
    val deck = screen.substringAfter('/', "").takeIf { it.isNotEmpty() }?.let { model.deck(it) }
    val scan = model.scan
    LifecycleEventEffect(Lifecycle.Event.ON_START) { model.checkWeekly() }
    val goBack: () -> Unit = {
        when {
            scan != null -> model.closeScan()
            screen.startsWith("form/") || screen.startsWith("live/") || screen.startsWith("site-") -> { screen = "deck/" + screen.substringAfter('/') }
            else -> { screen = "decks" }
        }
    }
    BackHandler(enabled = screen != "decks") { goBack() }

    when {
        screen == "settings" -> SettingsScreen(model, goBack)
        deck != null && screen.startsWith("form/") -> FormScreen(model, deck, goBack)
        deck != null && screen.startsWith("live/") -> LiveScanScreen(model, deck, goBack)
        deck != null && screen.startsWith("site-") ->
            SiteScreen(deck, DeckSite.valueOf(screen.substringBefore('/').removePrefix("site-")), goBack)
        deck != null && scan != null -> ScanScreen(model, deck, scan, goBack)
        deck != null -> DeckScreen(
            model, deck, goBack, openForm = { screen = "form/${deck.id}" }, openLive = { screen = "live/${deck.id}" },
            openSite = { screen = "site-${it.name}/${deck.id}" }
        )
        else -> {
            DeckListScreen(model, openDeck = { screen = "deck/$it" }, settings = { screen = "settings" })
            // Only here, so it never interrupts a scan or a form. Settings shows the download.
            UpdateOffer(model) { screen = "settings" }
        }
    }
}
