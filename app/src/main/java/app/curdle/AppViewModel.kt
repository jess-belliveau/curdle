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
    val prefs = Prefs(app)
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
    fun say(text: String, undoLabel: String? = null, undo: (() -> Unit)? = null) { messages.tryEmit(UiMessage(text, undoLabel, undo)) }
    private var syncJob: Job? = null

    /** A request to jump to a tab (and maybe a bag), e.g. from a home-screen widget. Cleared by whoever handles it. */
    data class OpenRequest(val tab: String, val bagId: String? = null)
    val openRequest = MutableStateFlow<OpenRequest?>(null)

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
        store.update { d ->
            val known = d.brews.map { it.id }.toSet()
            // Newly imported brews get your default gear; existing brews are left alone.
            d.copy(brews = BrewImporter.merge(d.brews, parsed).map { if (it.id !in known && it.gear.isEmpty()) it.copy(gear = defaultGear(d.gear, it.mode)) else it })
        }
        return store.data.value.brews.count { it.source == "scale" } - before
    }

    // ---- Debug ----
    fun logText(meta: PullMeta): String = store.readPull(meta)
    fun logFile(meta: PullMeta): java.io.File = store.pullFile(meta)

    /** Copies one raw log, byte for byte, to [out] (a file the user picked, e.g. on Google Drive). */
    fun exportLog(meta: PullMeta, out: java.io.OutputStream) = logFile(meta).inputStream().use { it.copyTo(out) }

    /**
     * Writes every raw log, oldest first, into a zip on [out], plus pulls.json describing each one.
     * The parser carries state across pulls, so the whole set is what reproduces the brew list.
     */
    fun exportAllLogs(out: java.io.OutputStream) {
        val pulls = store.data.value.pulls.sortedBy { it.time }
        java.util.zip.ZipOutputStream(out).use { zip ->
            pulls.forEachIndexed { i, p ->
                val f = logFile(p)
                if (!f.isFile) return@forEachIndexed
                zip.putNextEntry(java.util.zip.ZipEntry("logs/%03d-%s.log".format(i + 1, p.id)))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            zip.putNextEntry(java.util.zip.ZipEntry("pulls.json"))
            val index = pulls.joinToString(",\n", "[\n", "\n]\n") { p ->
                """  {"id": "${p.id}", "time": ${p.time}, "timeIso": "${java.time.Instant.ofEpochMilli(p.time)}", "bytes": ${p.bytes}, "complete": ${p.complete}, "file": ${logFile(p).isFile}}"""
            }
            zip.write(index.toByteArray())
            zip.closeEntry()
        }
    }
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
        return Brew(id = UUID.randomUUID().toString(), source = "manual", createdAt = now, sortKey = now,
            gear = defaultGear(store.data.value.gear, "pour-over"))
    }

    private fun defaultGear(all: List<Gear>, mode: String) =
        all.filter { it.isDefault && GearKind.appliesTo(it.kind, mode) }.map { GearRef(it.id, it.name, it.kind) }

    // ---- Gear ----
    fun saveGear(g: Gear) = store.update { d ->
        val gear = (if (d.gear.any { it.id == g.id }) d.gear.map { if (it.id == g.id) g else it } else d.gear + g)
            // One default per kind, except tools where several can be on.
            .map { if (g.isDefault && it.id != g.id && it.kind == g.kind && g.kind != GearKind.TOOL) it.copy(isDefault = false) else it }
        val ref = GearRef(g.id, g.name, g.kind)
        d.copy(gear = gear, brews = d.brews.map { b -> if (b.gear.any { it.id == g.id }) b.copy(gear = b.gear.map { if (it.id == g.id) ref else it }) else b })
    }
    fun deleteGear(id: String) = store.update { d -> d.copy(gear = d.gear.filterNot { it.id == id }) }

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
    fun saveBag(b: Bag) {
        val old = store.data.value.bags.firstOrNull { it.id == b.id }
        store.update { d ->
            d.copy(bags = if (old != null) d.bags.map { if (it.id == b.id) b else it } else listOf(b) + d.bags)
        }
        if (old != null && old.photo.isNotBlank() && old.photo != b.photo) store.deletePhoto(old.photo)
    }
    fun deleteBag(id: String) {
        val bag = store.data.value.bags.firstOrNull { it.id == id }
        store.update { d -> d.copy(bags = d.bags.filterNot { it.id == id }) }
        bag?.photo?.let { store.deletePhoto(it) }
    }

    fun bagPhoto(b: Bag): java.io.File? = store.photoFile(b.photo)
    fun saveBagPhoto(bagId: String, jpeg: ByteArray): String = store.writePhoto(bagId, jpeg)
    /** Drops a photo that was never saved with its bag (scan cancelled, or replaced before saving). */
    fun discardBagPhoto(name: String) {
        if (name.isNotBlank() && store.data.value.bags.none { it.photo == name }) store.deletePhoto(name)
    }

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
