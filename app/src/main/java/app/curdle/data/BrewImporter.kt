package app.curdle.data

import app.curdle.ble.ParsedBrew

object BrewImporter {
    /**
     * Merges brews parsed from all raw logs into the stored list. Existing brews keep every user edit;
     * only a missing date, or an inferred (not manually set) dose, is refreshed from the log.
     */
    fun merge(existing: List<Brew>, parsed: List<ParsedBrew>): List<Brew> {
        val byKey = existing.filter { it.key.isNotEmpty() }.associateBy { it.key }
        var lastDate = 0L
        val out = ArrayList<Brew>()
        val seen = HashSet<String>()
        parsed.forEachIndexed { i, p ->
            p.whenMs?.let { lastDate = it }
            val cur = byKey[p.key]
            seen.add(p.key)
            val date = p.whenMs ?: 0L
            if (cur == null) {
                out.add(Brew(
                    id = "scale:${p.key}", source = "scale", key = p.key, createdAt = date, sortKey = lastDate, seq = i,
                    mode = p.mode.takeIf { it != "?" } ?: "other", doseG = p.dose ?: 0f,
                    yieldG = p.weight ?: 0f, seconds = p.seconds, flag = p.flag,
                ))
            } else {
                out.add(cur.copy(
                    createdAt = if (cur.createdAt == 0L) date else cur.createdAt,
                    sortKey = lastDate, seq = i,
                    doseG = if (cur.doseManual) cur.doseG else (p.dose ?: cur.doseG),
                ))
            }
        }
        // Keep manual brews and any scale brews whose log is no longer parseable (never drop user data).
        existing.filter { it.key.isEmpty() || it.key !in seen }.forEach { out.add(it) }
        return out
    }
}
