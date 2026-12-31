package com.lyricpilote.app.core

data class LyricLine(val timeMs: Long, val text: String)

object Lrc {
    private val stamp = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")
    private val offsetTag = Regex("^\\[offset:\\s*([+-]?\\d+)\\s*]", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val wordStamp = Regex("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>")

    /** Lignes triées. Accepte plusieurs horodatages par ligne ; vide si le texte n'est pas minuté. */
    fun parse(raw: String): List<LyricLine> {
        // Convention LRC : un offset positif avance les paroles.
        val shift = offsetTag.find(raw)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        return raw.lineSequence().flatMap { line ->
            val trimmed = line.trim().removePrefix("\uFEFF")
            val times = mutableListOf<Long>()
            var end = 0
            while (true) {
                val m = stamp.matchAt(trimmed, end) ?: break
                val (min, sec, frac) = m.destructured
                val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').toLong()
                times += (min.toLong() * 60_000 + sec.toLong() * 1000 + ms - shift).coerceAtLeast(0)
                end = m.range.last + 1
            }
            val text = trimmed.substring(end).replace(wordStamp, "").trim()
            times.map { LyricLine(it, text) }
        }.sortedBy { it.timeMs }.toList()
    }

    fun plainLines(raw: String): List<String> = raw.lines().map { it.trim() }
        .filter { it.isNotEmpty() && !(it.startsWith("[") && it.endsWith("]")) }

    /** [offsetMs] positif : les paroles arrivent plus tard. */
    fun format(lines: List<LyricLine>, offsetMs: Long = 0): String = lines.joinToString("\n") {
        val cs = ((it.timeMs + offsetMs).coerceAtLeast(0) + 5) / 10
        "[%02d:%02d.%02d]%s".format(java.util.Locale.ROOT, cs / 6000, cs / 100 % 60, cs % 100, it.text)
    }

    /** Indice de la ligne chantée à [positionMs], ou -1 avant la première. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long, offsetMs: Long): Int {
        val p = positionMs - offsetMs
        var lo = 0
        var hi = lines.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= p) lo = mid + 1 else hi = mid
        }
        return lo - 1
    }
}
