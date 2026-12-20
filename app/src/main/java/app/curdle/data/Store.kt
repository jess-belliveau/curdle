package app.curdle.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File

/** Tiny JSON-file persistence. Plenty for an MVP; swap for Room when data grows. */
class Store(context: Context) {
    internal val dataFile = File(context.filesDir, "curdle.json")
    private val file get() = dataFile
    private val logDir = File(context.filesDir, "logs").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data

    private fun load(): AppData = runCatching {
        json.decodeFromString<AppData>(file.readText())
    }.getOrDefault(AppData())

    @Synchronized
    fun update(block: (AppData) -> AppData) {
        val next = block(_data.value)
        _data.value = next
        runCatching {
            val tmp = File(file.parentFile, "curdle.json.tmp")
            tmp.writeText(json.encodeToString(AppData.serializer(), next))
            tmp.renameTo(file)
        }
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
}
