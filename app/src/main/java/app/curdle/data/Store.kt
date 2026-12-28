package app.curdle.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File

/** Tiny JSON-file persistence. Plenty for an MVP; swap for Room when data grows. */
class Store(context: Context) {
    private val appContext = context.applicationContext
    internal val dataFile = File(context.filesDir, "curdle.json")
    private val file get() = dataFile
    private val logDir = File(context.filesDir, "logs").apply { mkdirs() }
    private val photoDir = File(context.filesDir, "bags").apply { mkdirs() }
    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data

    init { prunePhotos() }

    // ---- Bag photos ----
    fun photoFile(name: String): File? = name.takeIf { it.isNotBlank() }?.let { File(photoDir, it) }?.takeIf { it.isFile }

    /** Writes a bag's label photo and returns its file name. */
    fun writePhoto(bagId: String, jpeg: ByteArray): String {
        val name = "${bagId.filter { it.isLetterOrDigit() || it == '-' }}-${System.currentTimeMillis()}.jpg"
        val tmp = File(photoDir, "$name.tmp")
        tmp.writeBytes(jpeg)
        check(tmp.renameTo(File(photoDir, name))) { "Could not save the photo" }
        return name
    }

    fun deletePhoto(name: String) { photoFile(name)?.delete() }

    /** Removes photos no bag points at (a scan that was cancelled, or a crash mid-save). */
    private fun prunePhotos() {
        val keep = _data.value.bags.map { it.photo }.toSet()
        photoDir.listFiles()?.forEach { if (it.name !in keep) it.delete() }
    }

    private fun load(): AppData = read(file)

    @Synchronized
    fun update(block: (AppData) -> AppData) {
        val next = block(_data.value)
        _data.value = next
        runCatching {
            val tmp = File(file.parentFile, "curdle.json.tmp")
            tmp.writeText(json.encodeToString(AppData.serializer(), next))
            tmp.renameTo(file)
        }
        app.curdle.widget.Widgets.refresh(appContext)
    }

    /**
     * Persists a raw scale log to its own file BEFORE any parsing. The scale clears its log after
     * sending it, so this copy may be the only one. Throws if it can't be written.
     */
    fun savePull(text: String, complete: Boolean): PullMeta {
        val time = System.currentTimeMillis()
        val id = time.toString()
        val bytes = text.toByteArray()
        val tmp = File(logDir, "$id.log.tmp")
        tmp.writeBytes(bytes)
        check(tmp.renameTo(File(logDir, "$id.log"))) { "Could not save the scale log" }
        val meta = PullMeta(id, time, bytes.size, complete)
        update { it.copy(pulls = it.pulls + meta) }
        return meta
    }

    fun pullFile(meta: PullMeta): File = File(logDir, "${meta.id}.log")

    fun readPull(meta: PullMeta): String = runCatching { File(logDir, "${meta.id}.log").readText() }.getOrDefault("")

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        private fun read(file: File): AppData = runCatching {
            json.decodeFromString<AppData>(file.readText()).migrated()
        }.getOrDefault(AppData())

        /**
         * Reads the saved data without opening a [Store]. For widgets: a Store would prune bag photos,
         * which could delete one the app has just taken but not saved yet.
         */
        fun read(context: Context): AppData = read(File(context.filesDir, "curdle.json"))
    }
}
