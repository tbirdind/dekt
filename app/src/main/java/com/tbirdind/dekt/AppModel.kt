package com.tbirdind.dekt

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tbirdind.dekt.core.AppVersion
import com.tbirdind.dekt.core.CardDetector
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.NameIndex
import com.tbirdind.dekt.core.PileSplitter
import com.tbirdind.dekt.core.PlayFormat
import com.tbirdind.dekt.core.PlayerInfo
import com.tbirdind.dekt.core.ScannedCard
import com.tbirdind.dekt.core.Section
import com.tbirdind.dekt.core.Visibility
import com.tbirdind.dekt.data.CardNames
import com.tbirdind.dekt.data.DeckStore
import com.tbirdind.dekt.data.Release
import com.tbirdind.dekt.data.Updater
import com.tbirdind.dekt.scan.AiProvider
import com.tbirdind.dekt.scan.AiScanner
import com.tbirdind.dekt.scan.AiSettings
import com.tbirdind.dekt.scan.PhoneScanner
import com.tbirdind.dekt.scan.Photos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

/** Where things stand with updating the app itself. */
sealed interface AppUpdate {
    data object Idle : AppUpdate
    data object Checking : AppUpdate
    data object Latest : AppUpdate
    data class Available(val release: Release) : AppUpdate
    data class Downloading(val release: Release, val progress: Float) : AppUpdate
    /** [offered] is set once Android's installer has been opened, so it doesn't keep popping up. */
    data class Ready(val release: Release, val offered: Boolean = false) : AppUpdate
    data class Failed(val message: String) : AppUpdate
}

data class CardList(val count: Int, val updatedAt: Long)

/** The last answers given for a new deck, and which of them to reuse without asking. */
data class DeckDefaults(
    val play: PlayFormat?, val visibility: Visibility?, val rememberFormat: Boolean, val rememberVisibility: Boolean
)

data class Scan(
    val photos: List<Uri>,
    /** Whether a small group set apart from the rest should go to the sideboard. */
    val findSideboard: Boolean,
    val rotation: Int = 0,
    val busy: String? = null,
    val cards: List<ScannedCard> = emptyList(),
    val error: String? = null,
    val sideboardFound: Boolean = false
)

class AppModel(app: Application) : AndroidViewModel(app) {
    private val context: Context = app
    private val store = DeckStore(app)
    private val cardNames = CardNames(app)
    private val scanner by lazy { PhoneScanner() }
    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val saving = Mutex()
    private val loading = Mutex()
    private var scanJob: Job? = null

    var decks by mutableStateOf(store.load()); private set
    var index by mutableStateOf<NameIndex?>(null); private set
    var indexError by mutableStateOf<String?>(null); private set
    var cardList by mutableStateOf<CardList?>(null); private set
    var updatingCards by mutableStateOf(false); private set
    var cardUpdateResult by mutableStateOf<String?>(null); private set
    var scan by mutableStateOf<Scan?>(null); private set
    var ai by mutableStateOf(loadAi()); private set

    var officialSheet by mutableStateOf(settings.getBoolean("officialSheet", true)); private set

    fun useOfficialSheet(yes: Boolean) {
        officialSheet = yes
        settings.edit().putBoolean("officialSheet", yes).apply()
    }

    /** Whether to ask before a scan leaves the phone for an AI service. */
    var warnBeforeAi by mutableStateOf(settings.getBoolean("warnBeforeAi", true)); private set

    fun changeAiWarning(on: Boolean) {
        warnBeforeAi = on
        settings.edit().putBoolean("warnBeforeAi", on).apply()
    }

    var deckDefaults by mutableStateOf(
        DeckDefaults(
            PlayFormat.entries.firstOrNull { it.name == settings.getString("lastFormat", null) },
            Visibility.entries.firstOrNull { it.name == settings.getString("lastVisibility", null) },
            settings.getBoolean("rememberFormat", false), settings.getBoolean("rememberVisibility", true)
        )
    ); private set

    fun rememberFormat(on: Boolean) = saveDefaults(deckDefaults.copy(rememberFormat = on))
    fun rememberVisibility(on: Boolean) = saveDefaults(deckDefaults.copy(rememberVisibility = on))

    private fun saveDefaults(next: DeckDefaults) {
        deckDefaults = next
        settings.edit().putString("lastFormat", next.play?.name).putString("lastVisibility", next.visibility?.name)
            .putBoolean("rememberFormat", next.rememberFormat).putBoolean("rememberVisibility", next.rememberVisibility).apply()
    }

    /** Your name, player ID and deck designer, used to prefill every deck's registration form. */
    var player by mutableStateOf(loadPlayer()); private set

    private fun loadPlayer(): PlayerInfo {
        if (settings.contains("player_firstName")) {
            fun saved(field: String) = settings.getString("player_$field", "") ?: ""
            return PlayerInfo(firstName = saved("firstName"), lastName = saved("lastName"), playerId = saved("playerId"), designer = saved("designer"))
        }
        // Nothing saved yet, so start from what was typed on earlier decks, newest first.
        return decks.asReversed().fold(PlayerInfo()) { found, deck -> found.filledFrom(deck.info) }
    }

    fun savePlayer(info: PlayerInfo) {
        val next = info.reusable()
        if (next == player) return
        player = next
        settings.edit().putString("player_firstName", next.firstName).putString("player_lastName", next.lastName)
            .putString("player_playerId", next.playerId).putString("player_designer", next.designer).apply()
    }

    private val updater = Updater(app)
    private var updateJob: Job? = null
    val appVersion: String get() = updater.version
    var appUpdate by mutableStateOf<AppUpdate>(AppUpdate.Idle); private set

    fun checkForUpdate() = update {
        appUpdate = AppUpdate.Checking
        val release = findUpdate()
        appUpdate = if (release != null) AppUpdate.Available(release) else AppUpdate.Latest
    }

    private suspend fun findUpdate(): Release? =
        updater.check().also { settings.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply() }

    var weeklyUpdateCheck by mutableStateOf(settings.getBoolean("weeklyUpdateCheck", true)); private set

    fun changeWeeklyUpdateCheck(on: Boolean) {
        weeklyUpdateCheck = on
        settings.edit().putBoolean("weeklyUpdateCheck", on).apply()
        if (on) checkWeekly() else updateOffer = null
    }

    /** A new version the weekly check found, until the person answers. */
    var updateOffer by mutableStateOf<Release?>(null); private set

    fun dismissUpdateOffer() { updateOffer = null }

    /** Called whenever Dekt comes to the front. Says nothing unless there's something new, and tries again next time if it fails. */
    fun checkWeekly() {
        if (!weeklyUpdateCheck || updateJob?.isActive == true || appUpdate is AppUpdate.Ready) return
        if (!AppVersion.checkIsDue(settings.getLong("lastUpdateCheck", 0), System.currentTimeMillis())) return
        updateJob = viewModelScope.launch {
            try {
                findUpdate()?.let { appUpdate = AppUpdate.Available(it); updateOffer = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i("AppModel", "Weekly update check", e)
            }
        }
    }

    fun downloadUpdate(release: Release) = update {
        updateOffer = null
        appUpdate = AppUpdate.Downloading(release, 0f)
        updater.download(release) { progress ->
            viewModelScope.launch { if (appUpdate is AppUpdate.Downloading) appUpdate = AppUpdate.Downloading(release, progress) }
        }
        appUpdate = AppUpdate.Ready(release)
    }

    fun cancelUpdate() { updateJob?.cancel(); appUpdate = AppUpdate.Idle }

    fun installerOpened() { (appUpdate as? AppUpdate.Ready)?.let { appUpdate = it.copy(offered = true) } }

    private fun update(work: suspend () -> Unit) {
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AppModel", "App update", e)
                appUpdate = AppUpdate.Failed((e as? IOException)?.message ?: "Couldn't update. Try again, or use Open releases page.")
            }
        }
    }

    init { loadCards() }

    fun loadCards() {
        viewModelScope.launch {
            try {
                requireIndex()
                if (cardNames.isStale) {
                    // Pick up newly released cards; the saved list still works if this fails.
                    runCatching { loading.withLock { refreshCards() } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AppModel", "Card list", e)
            }
        }
    }

    private suspend fun requireIndex(): NameIndex = loading.withLock {
        index ?: try {
            indexError = null
            cardNames.load().also { showCards(it) }
        } catch (e: IOException) {
            indexError = "Couldn't download the card list. Connect to the internet and try again."
            throw IOException(indexError, e)
        }
    }

    /** The "Update card list" button in Settings. */
    fun updateCards() {
        if (updatingCards) return
        updatingCards = true
        cardUpdateResult = null
        viewModelScope.launch {
            try {
                loading.withLock {
                    val before = cardList?.count
                    refreshCards()
                    val added = cardNames.count - (before ?: cardNames.count)
                    cardUpdateResult = when {
                        before == null -> "Card list downloaded."
                        added > 1 -> "Updated. $added new cards added."
                        added == 1 -> "Updated. 1 new card added."
                        else -> "Updated. No new cards since last time."
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AppModel", "Card update", e)
                cardUpdateResult = if (index == null) "Couldn't download the card list. Check your internet and try again."
                else "Couldn't update. Your saved card list still works. Check your internet and try again."
            } finally {
                updatingCards = false
            }
        }
    }

    /** Call only while holding [loading], so two downloads can't overlap. */
    private suspend fun refreshCards() {
        cardNames.download()
        showCards(cardNames.load())
    }

    private fun showCards(loaded: NameIndex) {
        index = loaded
        indexError = null
        cardList = CardList(cardNames.count, cardNames.updatedAt)
    }

    // Decks

    fun deck(id: String) = decks.firstOrNull { it.id == id }

    fun newDeck(name: String, play: PlayFormat, visibility: Visibility): String {
        saveDefaults(deckDefaults.copy(play = play, visibility = visibility))
        val deck = Deck(UUID.randomUUID().toString(), name.trim().ifEmpty { "New deck" }, play.shape, play = play, visibility = visibility)
        saveAll(decks + deck)
        return deck.id
    }

    fun update(deck: Deck) = saveAll(decks.map { if (it.id == deck.id) deck else it })
    fun addCard(deckId: String, name: String, section: Section) { deck(deckId)?.let { update(it.add(name, 1, section)) } }

    fun setQuantity(deckId: String, name: String, section: Section, quantity: Int) {
        val deck = deck(deckId) ?: return
        val card = deck.cards.firstOrNull { it.name == name && it.section == section }
        if (card != null) update(deck.setQuantity(card, quantity)) else if (quantity > 0) update(deck.add(name, quantity, section))
    }

    fun delete(id: String) = saveAll(decks.filter { it.id != id })

    private fun saveAll(next: List<Deck>) {
        decks = next
        // Always writes the newest list, so quick edits can't be saved out of order.
        viewModelScope.launch { saving.withLock { val now = decks; withContext(Dispatchers.IO) { store.save(now) } } }
    }

    // Scanning

    fun startScan(photos: List<Uri>, findSideboard: Boolean, rotation: Int = 0) {
        if (photos.isEmpty()) return
        scanJob?.cancel()
        scan = Scan(photos, findSideboard, rotation, busy = "Getting the card list…")
        scanJob = viewModelScope.launch {
            readAll { index, uri ->
                val lines = scanner.read(Photos.load(context, uri, 5600, rotation))
                withContext(Dispatchers.Default) {
                    val reading = CardDetector(index).read(lines)
                    CardDetector.tally(reading.cards, if (findSideboard) PileSplitter.sideboard(reading) else emptySet())
                }
            }
        }
    }

    fun scanWithAi() {
        val current = scan ?: return
        scanJob?.cancel()
        scan = current.copy(busy = "Asking ${ai.provider.label}…", error = null)
        scanJob = viewModelScope.launch {
            readAll { index, uri -> AiScanner.read(Photos.load(context, uri, 2000, current.rotation), ai, index, current.findSideboard) }
        }
    }

    private suspend fun readAll(readPhoto: suspend (NameIndex, Uri) -> List<ScannedCard>) {
        val start = scan ?: return
        try {
            val index = requireIndex()
            val found = ArrayList<ScannedCard>()
            start.photos.forEachIndexed { i, uri ->
                scan = scan?.copy(busy = if (start.photos.size == 1) "Reading cards…" else "Reading photo ${i + 1} of ${start.photos.size}…")
                found += readPhoto(index, uri)
            }
            val merged = merge(found)
            scan = scan?.copy(busy = null, cards = merged, error = null, sideboardFound = merged.map { it.section }.distinct().size > 1)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AppModel", "Scan failed", e)
            scan = scan?.copy(busy = null, error = e.message ?: "Couldn't read that photo.")
        } catch (e: OutOfMemoryError) {
            scan = scan?.copy(busy = null, error = "That photo is too big for this phone's memory. Try a smaller one.")
        }
    }

    fun rotateScan() { scan?.let { startScan(it.photos, it.findSideboard, (it.rotation + 90) % 360) } }

    fun editScanned(position: Int, card: ScannedCard?) {
        val s = scan ?: return
        scan = s.copy(cards = s.cards.toMutableList().also { if (card == null || card.quantity < 1) it.removeAt(position) else it[position] = card })
    }

    fun moveScanned(position: Int, to: Section) {
        val s = scan ?: return
        scan = s.copy(cards = merge(s.cards.mapIndexed { i, c -> if (i == position) c.copy(section = to) else c }))
    }

    fun moveAllScanned(to: Section) { scan = scan?.let { s -> s.copy(sideboardFound = false, cards = merge(s.cards.map { it.copy(section = to) })) } }

    private fun merge(cards: List<ScannedCard>) = cards.groupBy { it.name to it.section }
        .map { (key, c) -> ScannedCard(key.first, c.sumOf { it.quantity }, c.any { it.needsCheck }, key.second) }

    fun acceptScan(deckId: String) {
        val s = scan ?: return
        deck(deckId)?.let { d -> update(s.cards.fold(d) { acc, c -> acc.add(c.name, c.quantity, c.section) }) }
        closeScan()
    }

    fun closeScan() { scanJob?.cancel(); scan = null }

    // AI settings. Each provider keeps its own key and model, saved as they're typed.

    private fun loadAi(): AiSettings {
        // Versions before 1.0.4 only had one key, for Claude.
        settings.getString("apiKey", null)?.let { old ->
            settings.edit().putString("key_CLAUDE", old).remove("apiKey").remove("aiModel").apply()
        }
        val saved = settings.getString("provider", null)
        return savedAi(AiProvider.entries.firstOrNull { it.name == saved } ?: AiProvider.CLAUDE)
    }

    private fun savedAi(p: AiProvider) =
        AiSettings(p, settings.getString("key_${p.name}", "") ?: "", settings.getString("model_${p.name}", "") ?: "")

    fun chooseProvider(p: AiProvider) {
        settings.edit().putString("provider", p.name).apply()
        ai = savedAi(p)
    }

    fun editAi(key: String = ai.key, model: String = ai.model) {
        ai = ai.copy(key = key.trim(), model = model.trim())
        settings.edit().putString("key_${ai.provider.name}", ai.key).putString("model_${ai.provider.name}", ai.model).apply()
    }
}
