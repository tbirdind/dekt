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

/**
 * A site Dekt can fill in. [asks] is what its new-deck form wants to know, [addCards] says how the cards get in,
 * and [finish] says what's left once they are.
 */
enum class DeckSite(
    val label: String, val host: String, val start: String, val asks: List<String>,
    val addCards: String, val finish: String, val list: (Deck) -> String
) {
    MOXFIELD(
        "Moxfield", "moxfield.com", "https://moxfield.com/decks/personal", listOf("name", "format", "visibility"),
        "Choose Paste in List to add the cards.", "Check it, then create the deck.", DeckExport::moxfield
    ),
    ARCHIDEKT(
        "Archidekt", "archidekt.com", "https://archidekt.com/", listOf("name", "format", "visibility"),
        "Create the deck, then tap Import cards on its page. Dekt pastes the cards in for you.", "Check it, then save the changes.", DeckExport::archidekt
    ),
    MELEE(
        "Melee", "melee.gg", "https://melee.gg/Profile/Decklists", listOf("name", "game", "format"),
        "Tap Create Decklist. Dekt then opens the Text Editor and pastes the cards in for you.",
        "Tap Convert, check the cards, then tap Finish and Exit.", DeckExport::melee
    );

    /** What the form filler needs to know about this site beyond the deck itself. */
    fun describe(to: JSONObject): JSONObject = to.put("asks", JSONArray(asks)).also {
        if (this == MELEE) {
            it.put("newForm", JSONArray(listOf("Create New Decklist", "Create Decklist")))
            it.put("game", JSONArray(listOf("Magic: The Gathering", "Magic the Gathering", "Magic")))
            it.put("opener", JSONArray(listOf("Text Editor")))
        }
    }

    fun owns(url: Uri): Boolean = url.scheme == "https" && url.host.orEmpty().let { it == host || it.endsWith(".$host") }

    companion object {
        /** Forgets every site's sign-in on this phone. */
        fun signOut() {
            CookieManager.getInstance().run { removeAllCookies(null); flush() }
            WebStorage.getInstance().deleteAllData()
        }
    }
}

private data class FillStatus(val signIn: Boolean = false, val busy: Boolean = false, val done: Set<String> = emptySet(), val broken: Boolean = false)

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
        web.evaluateJavascript("$script(${site.describe(details)})") { reply ->
            status = runCatching {
                val o = JSONObject(JSONTokener(reply).nextValue() as String)
                val done = o.getJSONArray("done")
                FillStatus(o.getBoolean("signIn"), o.getBoolean("busy"), (0 until done.length()).mapTo(HashSet()) { done.getString(it) }, o.has("error"))
            }.getOrDefault(FillStatus(broken = true))
        }
    }

    /** Copies how the site built its form, so a form Dekt can't fill can be fixed. Nothing typed in is included. */
    fun copyForm() {
        if (web.url?.let { site.owns(Uri.parse(it)) } != true) return
        web.evaluateJavascript("$script(${JSONObject().put("describe", true)})") { reply ->
            // Even a page Dekt can't read at all gives something to go on.
            val details = runCatching { JSONTokener(reply).nextValue() as String }.getOrDefault("The page gave no answer: $reply")
            copyText(context, "Form details", "Dekt ${appVersion(context)}, ${site.label}\n$details")
            toast(context, "Form details copied. Paste them to Claude.")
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
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = { tried = true; fill(force = true) }, enabled = !status.signIn && !status.busy) { Text("Fill in") }
                    TextButton(onClick = { copyText(context, "${site.label} decklist", list); toast(context, "Decklist copied") }) { Text("Copy list") }
                    TextButton(onClick = { web.reload() }) { Text("Reload") }
                    TextButton(onClick = back) { Text("Back to Dekt") }
                    if (status.broken || (tried && !status.busy && site.asks.any { it !in status.done })) {
                        TextButton(onClick = { copyForm() }) { Text("Copy form details") }
                    }
                }
            }
        }
    }
}

private fun advice(site: DeckSite, status: FillStatus, tried: Boolean): String {
    if (status.signIn) return "Sign in to ${site.label}. Dekt doesn't see your password."
    if (status.broken) return "Dekt couldn't read this page. Tap Copy form details so it can be fixed, or use Copy list."
    if (status.busy) return "Filling in the form…"
    val done = status.done
    if (done.isEmpty()) {
        return if (tried) "Dekt couldn't fill in this page. If ${site.label}'s new deck form is open, tap Copy form details so it can be fixed."
        else "Sign in if you need to, then start a new ${if (site == DeckSite.MELEE) "decklist" else "deck"} on ${site.label}. Dekt fills in the form when it opens."
    }
    val missing = site.asks.filter { it !in done }
    return buildString {
        append("Filled in: ${(site.asks + "list").filter { it in done }.joinToString()}. ")
        if (missing.isNotEmpty()) append("Set the ${missing.joinToString(" and ")} yourself. ")
        append(if ("list" in done) site.finish else site.addCards)
    }
}

private fun appVersion(context: android.content.Context) =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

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
