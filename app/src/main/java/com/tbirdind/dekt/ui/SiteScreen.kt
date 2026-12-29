package com.tbirdind.dekt.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckExport
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

enum class DeckSite(val label: String, val host: String, val start: String, val list: (Deck) -> String) {
    MOXFIELD("Moxfield", "moxfield.com", "https://moxfield.com/decks/personal", DeckExport::moxfield),
    ARCHIDEKT("Archidekt", "archidekt.com", "https://archidekt.com/", DeckExport::archidekt);

    fun owns(url: Uri): Boolean = url.scheme == "https" && url.host.orEmpty().let { it == host || it.endsWith(".$host") }

    companion object {
        /** Forgets both sites' sign-ins on this phone. */
        fun signOut() {
            CookieManager.getInstance().run { removeAllCookies(null); flush() }
            WebStorage.getInstance().deleteAllData()
        }
    }
}

private data class FillStatus(val signIn: Boolean = false, val done: Set<String> = emptySet())

/**
 * The real website, with a helper bar that fills in its new-deck form. You sign in on the site itself:
 * Dekt never sees or saves the password, and the site keeps you signed in the way a browser does.
 */
@Composable
fun SiteScreen(deck: Deck, site: DeckSite, back: () -> Unit) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf(FillStatus()) }
    var tried by remember { mutableStateOf(false) }
    val web = remember { siteView(context, site) { loading = it } }
    val script = remember { context.assets.open("fill_deck.js").bufferedReader().use { it.readText() } }
    val list = remember(deck) { site.list(deck) }

    fun fill(force: Boolean) {
        // Only ever run on the site itself, never on a page it links to.
        if (web.url?.let { site.owns(Uri.parse(it)) } != true) return
        val details = JSONObject()
            .put("name", deck.name).put("format", JSONArray(deck.play?.siteNames.orEmpty()))
            .put("visibility", deck.visibility?.label.orEmpty()).put("list", list).put("force", force)
        web.evaluateJavascript("$script($details)") { reply ->
            runCatching {
                val o = JSONObject(JSONTokener(reply).nextValue() as String)
                val done = o.getJSONArray("done")
                status = FillStatus(o.getBoolean("signIn"), (0 until done.length()).mapTo(HashSet()) { done.getString(it) })
            }
        }
    }

    LaunchedEffect(web) {
        web.loadUrl(site.start)
        while (true) { delay(1200); fill(force = false) }
    }
    BackHandler { if (web.canGoBack()) web.goBack() else back() }

    Screen(title = "Create on ${site.label}", back = back) { inner ->
        Column(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).imePadding()) {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            AndroidView(
                factory = { web }, modifier = Modifier.weight(1f).fillMaxWidth(),
                onRelease = { CookieManager.getInstance().flush(); it.destroy() }
            )
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(advice(site, status, tried), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { tried = true; fill(force = true) }, enabled = !status.signIn) { Text("Fill in") }
                    TextButton(onClick = { copyText(context, "${site.label} decklist", list); toast(context, "Decklist copied") }) { Text("Copy list") }
                    TextButton(onClick = { web.reload() }) { Text("Reload") }
                }
            }
        }
    }
}

private fun advice(site: DeckSite, status: FillStatus, tried: Boolean): String {
    if (status.signIn) return "Sign in to ${site.label}. Dekt doesn't see your password."
    val done = status.done
    if (done.isEmpty()) {
        return if (tried) "Dekt couldn't find the form. Open ${site.label}'s new deck form and tap Fill in, or use Copy list."
        else "Sign in if you need to, then start a new deck on ${site.label}. Dekt fills in the form when it opens."
    }
    val missing = listOf("name", "format", "visibility").filter { it !in done }
    return buildString {
        append("Filled in: ${listOf("name", "format", "visibility", "list").filter { it in done }.joinToString()}. ")
        if (missing.isNotEmpty()) append("Set the ${missing.joinToString(" and ")} yourself. ")
        append(if ("list" in done) "Check it, then save or create the deck on the site." else "Open the site's paste or import box to add the cards.")
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun siteView(context: android.content.Context, site: DeckSite, onLoading: (Boolean) -> Unit) = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, progress: Int) = onLoading(progress < 100)
    }
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame || site.owns(request.url)) return false
            // Links to other sites open in the browser. Ads can't move the page on their own.
            if (request.hasGesture() && request.url.scheme in listOf("https", "http")) {
                openOutside(context, Intent(Intent.ACTION_VIEW, request.url))
            }
            return true
        }
    }
}
