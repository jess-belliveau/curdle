package app.curdle

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.curdle.ble.*
import app.curdle.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

data class UiMessage(val text: String, val undoLabel: String? = null, val undo: (() -> Unit)? = null)

sealed interface SyncState {
    data object Idle : SyncState
    data class Working(val message: String) : SyncState
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    val client = LumicurveClient(app)
    val data: StateFlow<AppData> = store.data
    val recipes: StateFlow<List<Recipe>> = store.data
        .map { BuiltInRecipes.all + it.recipes }
        .stateIn(viewModelScope, SharingStarted.Eagerly, BuiltInRecipes.all)

    /** Brews to show, newest first. */
    val brews: StateFlow<List<Brew>> = store.data
        .map { d -> d.brews.filterNot { it.hidden }.sortedWith(compareByDescending<Brew> { it.sortKey }.thenByDescending { it.seq }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _sync = MutableStateFlow<SyncState>(SyncState.Idle)
    val sync: StateFlow<SyncState> = _sync
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 8)
    private fun say(text: String, undoLabel: String? = null, undo: (() -> Unit)? = null) { messages.tryEmit(UiMessage(text, undoLabel, undo)) }
    private var syncJob: Job? = null

    /** Pull the scale's log, persist the raw text first, then derive brews from every stored log. */
    fun syncFrom(address: String) {
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch {
            _sync.value = SyncState.Working("Connecting…")
            try {
                val r = client.pull(address) { _sync.value = SyncState.Working(it) }
                // The scale may have cleared its copy: save before anything else.
                if (r.text.isNotEmpty() || r.complete) store.savePull(r.text, r.complete)
                val added = reimport()
                val note = when {
                    r.total == null -> "The scale sent no log."
                    !r.complete -> "Transfer was incomplete; kept what arrived."
                    else -> ""
                }
                say(listOf("Synced: $added new brew${if (added == 1) "" else "s"}.", note,
                    if (!r.clockSet) "Couldn't set the scale's clock." else "").filter { it.isNotBlank() }.joinToString(" "))
            } catch (e: ScaleException) {
                say(e.message ?: "Sync failed")
            } catch (e: Exception) {
                say("Sync failed: ${e.message}")
            } finally {
                _sync.value = SyncState.Idle
            }
        }
    }

    /** Re-derives scale brews from all saved raw logs; returns how many are new. */
    fun reimport(): Int {
        val pulls = store.data.value.pulls.sortedBy { it.time }.map { LogPull(it.id, it.time, store.readPull(it)) }
        val parsed = LumicurveLog.parse(pulls)
        val before = store.data.value.brews.count { it.source == "scale" }
        store.update { d -> d.copy(brews = BrewImporter.merge(d.brews, parsed)) }
        return store.data.value.brews.count { it.source == "scale" } - before
    }

    // ---- Debug ----
    fun logText(meta: PullMeta): String = store.readPull(meta)
    fun logFile(meta: PullMeta): java.io.File = store.pullFile(meta)
    fun dataFileBytes(): Long = store.dataFile.length()

    // ---- Brews ----
    fun saveBrew(b: Brew) = store.update { d ->
        val old = d.brews.firstOrNull { it.id == b.id }
        var bags = d.bags
        // Keep bag weights consistent: refund the old assignment, charge the new one.
        if (old?.bagId != null) bags = bags.map { if (it.id == old.bagId) it.copy(weightG = it.weightG + old.doseG.toInt()) else it }
        if (b.bagId != null) bags = bags.map { if (it.id == b.bagId) it.copy(weightG = (it.weightG - b.doseG.toInt()).coerceAtLeast(0)) else it }
        d.copy(bags = bags, brews = if (old != null) d.brews.map { if (it.id == b.id) b else it } else d.brews + b)
    }

    fun newManualBrew(): Brew {
        val now = System.currentTimeMillis()
        return Brew(id = UUID.randomUUID().toString(), source = "manual", createdAt = now, sortKey = now)
    }

    private fun adjustBag(bags: List<Bag>, id: String?, deltaG: Int) =
        if (id == null) bags else bags.map { if (it.id == id) it.copy(weightG = (it.weightG + deltaG).coerceAtLeast(0)) else it }

    fun setFavorite(id: String, value: Boolean) = store.update { d ->
        d.copy(brews = d.brews.map { if (it.id == id) it.copy(favorite = value) else it })
    }

    fun setArchived(id: String, value: Boolean) = store.update { d ->
        d.copy(brews = d.brews.map { if (it.id == id) it.copy(archived = value) else it })
    }

    fun toggleFavorite(b: Brew) {
        setFavorite(b.id, !b.favorite)
    }

    fun toggleArchive(b: Brew) {
        val now = !b.archived
        setArchived(b.id, now)
        say(if (now) "Brew archived" else "Brew restored from archive", "Undo") { setArchived(b.id, b.archived) }
    }

    /** Scale brews are hidden (a re-parse of the saved log would otherwise bring them back); manual brews are removed. */
    fun deleteBrew(b: Brew) {
        store.update { d ->
            d.copy(
                bags = adjustBag(d.bags, b.bagId, b.doseG.toInt()), // give the dose back to the bag
                brews = if (b.source == "scale") d.brews.map { if (it.id == b.id) it.copy(hidden = true) else it }
                else d.brews.filterNot { it.id == b.id },
            )
        }
        say("Brew deleted", "Undo") { restoreBrew(b) }
    }

    private fun restoreBrew(b: Brew) = store.update { d ->
        d.copy(
            bags = adjustBag(d.bags, b.bagId, -b.doseG.toInt()),
            brews = if (d.brews.any { it.id == b.id }) d.brews.map { if (it.id == b.id) it.copy(hidden = false) else it }
            else d.brews + b.copy(hidden = false),
        )
    }

    // ---- Bags ----
    fun saveBag(b: Bag) = store.update { d ->
        d.copy(bags = if (d.bags.any { it.id == b.id }) d.bags.map { if (it.id == b.id) b else it } else listOf(b) + d.bags)
    }
    fun deleteBag(id: String) = store.update { d -> d.copy(bags = d.bags.filterNot { it.id == id }) }

    // ---- Recipes ----
    fun saveRecipe(r: Recipe) = store.update { d ->
        d.copy(recipes = if (d.recipes.any { it.id == r.id }) d.recipes.map { if (it.id == r.id) r else it } else listOf(r) + d.recipes)
    }
    fun deleteRecipe(id: String) = store.update { d -> d.copy(recipes = d.recipes.filterNot { it.id == id }) }

    /** Returns true if the text contained a Curdle recipe. */
    fun importRecipe(text: String): Boolean {
        val r = RecipeShare.decode(text)
        if (r == null) { say("No Curdle recipe found in that text"); return false }
        saveRecipe(r)
        say("Imported “${r.title}”")
        return true
    }

    override fun onCleared() { client.stopScan() }
}
