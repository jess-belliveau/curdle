package app.curdle.ble

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Kotlin port of the log parser from https://github.com/mghdevfun/mavo-brew-data (MIT License,
 * Copyright (c) mghdevfun). Derives brews from the scale's debug log.
 *
 * Dose is inferred, not logged: espresso = last settled 10-20 g reading before the brew is armed;
 * pour-over = the settled weight when leaving the setup screen. Always let the user correct it.
 */
data class LogPull(val id: String, val time: Long, val text: String, val imported: Boolean = false)

data class ParsedBrew(
    val key: String,
    val synced: Long,
    val clock: String,
    val era: Int,
    val at: Long,
    var whenMs: Long?,
    val mode: String,
    val dose: Float?,
    val weight: Float?,
    val seconds: Int,
    val flag: String,
)

/** One weight reading found in the log. [settled] = a `lock=` (0.1 g) value; otherwise a live `restart=` (0.05 g) value. */
data class WeightSample(val tSec: Float, val grams: Float, val settled: Boolean)

object LumicurveLog {
    private val reWeight = Regex("""\[SW\] (?:com )?(?:restart=(-?\d+),|lock=\d+-(\d+)-(\d),)""")
    private val reDone = Regex("""\[MP\] weight num (\d+) time (\d+)""")
    private val reStep = Regex("""\[MP\] change step (\d+) 10$""")
    private val reClock = Regex("""^\[([ \d]+):([ \d]+):([ \d]+)]""")
    private val reDate = Regex("""\[SYS] Date:(\d+)-(\d+)-(\d+)""")
    private val reRtc = Regex("""\[RTC] set utc ts=(\d+),zone=(-?\d+)""")
    private val realFrom = LocalDate.of(2025, 1, 1).toEpochDay()
    private val modes = mapOf(11 to "espresso", 9 to "pour-over")
    private const val DAY = 86400L

    /** Pulls must be oldest first; parser state carries across pulls. */
    fun parse(pulls: List<LogPull>, zone: ZoneId = ZoneId.systemDefault()): List<ParsedBrew> {
        val brews = ArrayList<ParsedBrew>()
        var grams: Float? = null
        var mode = "?"; var flag = ""
        var seen: Float? = null; var dose: Float? = null; var settled: Float? = null; var pourDose: Float? = null
        var era = 0; var day = 0L; var lastDate: Long? = null; var prevSecs: Long? = null
        var now = 0L; var real = false
        fun p(s: String) = s.trim().toInt()

        for (pull in pulls) {
            val lines = pull.text.split("\n")
            val first = brews.size
            for ((i, line) in lines.withIndex()) {
                val c = reClock.find(line)
                if (c != null) {
                    val secs = p(c.groupValues[1]) * 3600L + p(c.groupValues[2]) * 60L + p(c.groupValues[3])
                    val d = reDate.find(line)
                    val rtc = reRtc.find(line)
                    if (rtc != null) {
                        era++; real = true
                        day = Math.floorDiv(rtc.groupValues[1].toLong() + rtc.groupValues[2].toLong() * 3600, DAY)
                        lastDate = day; prevSecs = null
                        continue
                    }
                    if (d != null) {
                        val stamp = LocalDate.of(2000 + d.groupValues[1].toInt(), d.groupValues[2].toInt(), d.groupValues[3].toInt()).toEpochDay()
                        if (lastDate != null && (stamp < lastDate || stamp > lastDate + 30)) era++
                        lastDate = stamp; day = stamp
                        real = stamp >= realFrom && stamp < realFrom + 40 * 365
                    } else if (prevSecs != null && secs < prevSecs - DAY / 2) {
                        day++
                    }
                    prevSecs = secs
                    now = day * DAY + secs
                }
                val m = reWeight.find(line)
                if (m != null) {
                    if (m.groups[1] != null) {
                        grams = m.groupValues[1].toInt() / 20f
                    } else {
                        val g = m.groupValues[2].toInt() / 10f * (if (m.groupValues[3] == "1") -1 else 1)
                        settled = g; grams = g
                        if (g in 10f..20f) seen = g
                    }
                } else if (line.contains("espresso cup start")) {
                    dose = seen
                } else if (line.contains("[MP] change step 8 9")) {
                    pourDose = settled?.takeIf { it in 5f..100f }
                } else if (reStep.find(line) != null) {
                    mode = modes[reStep.find(line)!!.groupValues[1].toInt()] ?: "?"
                } else if (line.contains("cup up stop")) {
                    flag = "cup lifted early, weight unreliable"
                } else {
                    val done = reDone.find(line)
                    if (done != null) {
                        val clock = if (c != null) listOf(1, 2, 3).joinToString(":") { p(c.groupValues[it]).toString().padStart(2, '0') } else "?"
                        brews.add(ParsedBrew(
                            key = "${pull.id}:$i", synced = pull.time, clock = clock, era = era, at = now,
                            whenMs = if (real) wallClock(now, zone) else null, mode = mode,
                            dose = when (mode) { "espresso" -> dose; "pour-over" -> pourDose; else -> null },
                            weight = grams, seconds = done.groupValues[2].toInt(), flag = flag,
                        ))
                        mode = "?"; flag = ""; seen = null; dose = null; pourDose = null
                    }
                }
            }
            if (!pull.imported && pull.time != 0L) {
                for (b in brews.subList(first, brews.size)) {
                    if (b.whenMs == null && b.era == era && b.at <= now) b.whenMs = pull.time - (now - b.at) * 1000
                }
            }
        }
        return brews
    }

    /** First line of the window belonging to the brew that ends at [endIdx]: just after the previous brew's end line. */
    fun windowStart(lines: List<String>, endIdx: Int): Int {
        var i = endIdx - 1
        while (i >= 0 && !reDone.containsMatchIn(lines[i])) i--
        return i + 1
    }

    /** Weight readings (live and settled) in lines[from..to], with time in seconds from the first one. */
    fun samples(lines: List<String>, from: Int, to: Int): List<WeightSample> {
        val out = ArrayList<WeightSample>()
        var base: Long? = null; var prev = -1L; var wrap = 0L
        for (i in from.coerceAtLeast(0)..to.coerceAtMost(lines.lastIndex)) {
            val line = lines[i]
            val c = reClock.find(line) ?: continue
            val m = reWeight.find(line) ?: continue
            var secs = c.groupValues[1].trim().toInt() * 3600L + c.groupValues[2].trim().toInt() * 60L + c.groupValues[3].trim().toInt()
            if (prev >= 0 && secs + wrap < prev - 43200) wrap += DAY
            secs += wrap; prev = secs
            if (base == null) base = secs
            val live = m.groups[1] != null
            val g = if (live) m.groupValues[1].toInt() / 20f
            else m.groupValues[2].toInt() / 10f * (if (m.groupValues[3] == "1") -1 else 1)
            out.add(WeightSample((secs - base).toFloat(), g, !live))
        }
        return out
    }

    /** Scale-local seconds since 1970, read as this device's local time. */
    private fun wallClock(secs: Long, zone: ZoneId): Long =
        LocalDateTime.ofEpochSecond(secs, 0, ZoneOffset.UTC).atZone(zone).toInstant().toEpochMilli()
}
