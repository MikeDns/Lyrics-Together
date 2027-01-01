package com.lyricpilote.app.core

import java.text.Normalizer
import kotlin.math.abs

/** Une phrase entendue par le téléphone, à l'instant où elle commence. */
data class Heard(val timeMs: Long, val text: String)

/** Paroles tirées de l'écoute. [songs] : ce qui a été reconnu, dans l'ordre ; vide si tout vient de la transcription. */
data class Hearsay(val lines: List<LyricLine>, val sure: Boolean, val songs: List<Candidate>)

/**
 * Retrouve une chanson par ce qui y est chanté, quand le nom du fichier ne suffit pas.
 * La base de paroles ne se cherche que par titre : on lui propose les phrases qui reviennent,
 * car un refrain contient souvent le titre, puis on compare ses réponses à ce qui a été entendu.
 */
object Hearing {
    /** Les phrases sont datées un peu tôt : écart médian mesuré sur des chansons calées à la main. */
    private const val EARLY_MS = 300L
    private const val CLOSE_MS = 900L
    private const val FLOOR = .15
    private const val MIN_PAIRS = 10

    private val aside = Regex("\\[[^]]*]|\\([^)]*\\)|\\*[^*]*\\*|[♪♫~]+")
    /** Ce que le modèle écrit sur de la musique seule, appris dans des sous-titres. */
    private const val LONG_MS = 7 * 60_000L
    private const val WINDOW_MS = 100_000L
    private val invented = Regex("amara\\.org|sous-titr|subtitles? by|thanks? (?:you )?for watching|merci d'avoir regard", RegexOption.IGNORE_CASE)
    private val gap = Regex("[^\\p{L}\\p{N}]+")
    private val small = ("the a an of to in on and or is are was be it its i im you your he she we they my me so that this for with as at by from oh ooh yeah la na hey will ill all " +
        "le les un une des de du d l et ou est sont a au aux en je j tu il elle on nous vous ils mon ma mes ton ta tes son sa ses que qui qu ce c ne n pas pour dans sur se s me m te t y oh ouais").split(' ').toSet()

    fun words(s: String): List<String> = Normalizer.normalize(s.replace("'", "").replace("’", ""), Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "").lowercase().split(gap).filter { it.isNotEmpty() }

    fun clean(raw: List<Heard>): List<Heard> = raw.mapNotNull { h ->
        val text = h.text.replace(aside, " ").replace(Regex("\\s+"), " ").trim(' ', '-', '–')
        val w = words(text)
        // Un même mot en boucle : le modèle s'est perdu sur un passage sans voix.
        val lost = w.size >= 8 && w.toSet().size * 4 <= w.size
        if (w.isEmpty() || lost || invented.containsMatchIn(text)) null else Heard(h.timeMs + EARLY_MS, text)
    }

    /** Ce que l'on demande à la base, du plus prometteur au moins prometteur. */
    fun queries(heard: List<Heard>, max: Int = 8): List<String> {
        val count = HashMap<List<String>, Double>()
        val shown = HashMap<List<String>, String>()
        // Une virgule sépare deux idées : un titre ne la traverse pas.
        for (clause in heard.flatMap { it.text.split(Regex("[,.;:!?…\"«»]+")) }) {
            val said = clause.trim().split(Regex("\\s+")).filter { words(it).isNotEmpty() }
            val key = said.map { words(it).joinToString("") }
            for (n in 1..5) for (i in 0..said.size - n) {
                if (key[i] in small && n > 1 && i > 0 || key[i + n - 1] in small) continue
                val k = key.subList(i, i + n).toList()
                if (k.all { it in small } || n == 1 && k[0].length < 5) continue
                // Un titre ouvre ou ferme souvent la phrase qui le contient.
                val place = 1 + (if (i == 0) .4 else .0) + (if (i + n == said.size) .4 else .0)
                count[k] = (count[k] ?: .0) + place; shown.getOrPut(k) { said.subList(i, i + n).joinToString(" ") }
            }
        }
        fun weight(k: List<String>) = count.getValue(k) * when (k.size) { 1 -> .7; 2 -> 1.2; 3 -> 1.5; 4 -> 1.5; else -> 1.3 }
        val ranked = count.keys.sortedWith(compareByDescending<List<String>> { weight(it) }.thenBy { it.joinToString(" ") })
        val out = ArrayList<List<String>>()
        // Une phrase voisine d'une autre déjà retenue n'apprendrait rien de plus ; quelques places vont aux titres d'un seul mot.
        fun take(from: List<List<String>>, limit: Int) { var n = 0; for (k in from) {
            if (n == limit) break
            if (out.none { o -> (o.toSet() intersect k.toSet()).size >= maxOf(2, minOf(o.size, k.size)) && abs(o.size - k.size) < 2 }) { out += k; n++ }
        } }
        take(ranked.filter { it.size > 1 }, max - 3); take(ranked.filter { it.size == 1 }, 3)
        return out.sortedByDescending(::weight).map { shown.getValue(it) }
    }

    private fun pairs(w: List<String>) = w.zipWithNext()
    private fun lyricsOf(c: Candidate) = c.synced?.let { s -> Lrc.parse(s).map { it.text }.filter { it.isNotBlank() } }?.takeIf { it.isNotEmpty() } ?: Lrc.plainLines(c.plain.orEmpty())

    /** Le passage de [heard] que ces paroles expliquent le mieux, ou null si la ressemblance ne prouve rien. */
    private class Cover(val from: Int, val to: Int, val worth: Double)
    private fun cover(heard: List<List<String>>, lyrics: Set<Pair<String, String>>): Cover? {
        var best: Cover? = null
        var start = 0
        var sum = 0.0
        heard.forEachIndexed { i, w ->
            val p = pairs(w)
            if (sum <= 0) { sum = 0.0; start = i }
            sum += p.count { it in lyrics } - FLOOR * p.size
            if (sum > (best?.worth ?: 0.0)) best = Cover(start, i, sum)
        }
        return best?.takeIf { c -> heard.subList(c.from, c.to + 1).flatMap(::pairs).filter { it in lyrics }.toSet().size >= MIN_PAIRS }
    }

    /** Part de ce qui est entendu que ces paroles contiennent. */
    fun likeness(heard: List<Heard>, lyrics: String): Double {
        val l = pairs(words(lyrics)).toSet()
        val h = heard.flatMap { pairs(words(it.text)) }.toSet()
        return if (h.isEmpty()) 0.0 else h.count { it in l }.toDouble() / h.size
    }

    /**
     * [hints] : recherches tirées du nom du fichier, essayées d'abord. [given] : paroles déjà connues, à caler. [search] interroge la base.
     * Un enregistrement peut enchaîner plusieurs chants : chaque passage inexpliqué est cherché à son tour.
     */
    suspend fun recognize(heard: List<Heard>, durationMs: Long, hints: List<String>, given: List<Candidate> = emptyList(), search: suspend (String) -> List<Candidate>): Hearsay {
        // Une heure de musique contient une quinzaine de chants : les recherches suivent la durée.
        var budget = 30 + ((heard.lastOrNull()?.timeMs ?: 0) / 30_000).toInt().coerceAtMost(240)
        var missed = 0
        val asked = HashSet<String>()
        val known = LinkedHashMap<Long, Candidate>().apply { given.forEach { put(it.id, it) } }
        val texts = HashMap<Long, Set<Pair<String, String>>>()
        fun explains(said: List<List<String>>, c: Candidate) = cover(said, texts.getOrPut(c.id) { pairs(lyricsOf(c).flatMap(::words)).toSet() })
        suspend fun ask(q: String): List<Candidate> {
            if (budget <= 0 || !asked.add(q.lowercase())) return emptyList()
            budget--
            // Sur un long fichier, une réponse manquée ne doit pas perdre tout le reste.
            val got = try { search(q).also { missed = 0 } } catch (e: java.io.IOException) { if (++missed > 2) throw e; emptyList() }
            got.forEach { known[it.id] = it }
            return got
        }

        suspend fun part(from: Int, to: Int, top: Boolean): List<Part> {
            val here = heard.subList(from, to)
            val said = here.map { words(it.text) }
            if (said.sumOf { it.size } < 25) return emptyList()
            fun best(): List<Pair<Candidate, Cover>> = known.values.mapNotNull { c -> explains(said, c)?.let { c to it } }.sortedByDescending { it.second.worth }
            val total = said.sumOf { pairs(it).size }
            if (top) hints.forEach { ask(it) }
            val long = here.last().timeMs - here.first().timeMs > LONG_MS
            // Dans une longue suite de chants, aucun refrain ne domine : on cherche fenêtre par fenêtre.
            if (long && top) here.groupBy { it.timeMs / WINDOW_MS }.values.forEach { w ->
                val inside = w.map { words(it.text) }
                val all = inside.sumOf { pairs(it).size }
                fun known(c: Collection<Candidate>) = c.any { (explains(inside, it)?.worth ?: 0.0) > all * .35 }
                if (!known(known.values)) for (q in queries(w, 6)) if (known(ask(q))) break
            }
            var found = best()
            if (!long) for (q in queries(here)) {
                // Assez ressemblant pour ne plus chercher.
                if (found.isNotEmpty() && found[0].second.worth > total * .35) break
                ask(q); found = best()
            }
            val (_, span) = found.firstOrNull() ?: return emptyList()
            // Plusieurs fiches portent le même texte : on garde celle dont le minutage tombe juste.
            val same = found.filter { it.second.worth >= span.worth * .85 }.map { it.first }
            val fits = same.filter { it.synced != null }.mapNotNull { c -> offset(here.subList(span.from, span.to + 1), Lrc.parse(c.synced!!))?.let { c to it } }
            val fit = fits.minWithOrNull(compareBy({ -it.second.second }, { abs(it.first.durationMs - durationMs) }))
            val p = Part(from + span.from, from + span.to + 1, fit?.first ?: same.minBy { abs(it.durationMs - durationMs) }, fit?.second?.first)
            return part(from, p.from, false) + p + part(p.to, to, false)
        }

        val parts = part(0, heard.size, true)
        val lines = ArrayList<LyricLine>()
        var at = 0
        for ((i, p) in parts.withIndex()) {
            val alone = parts.size == 1 && p.offset != null
            if (!alone) for (h in heard.subList(at, p.from)) lines += LyricLine(h.timeMs, h.text)
            if (p.offset != null) {
                val start = heard[p.from].timeMs - CLOSE_MS
                val end = if (i == parts.lastIndex && p.to == heard.size) Long.MAX_VALUE else heard.getOrNull(p.to)?.let { it.timeMs - CLOSE_MS } ?: Long.MAX_VALUE
                lines += Lrc.parse(p.song.synced!!).map { it.copy(timeMs = (it.timeMs + p.offset).coerceAtLeast(0)) }.filter { alone || it.timeMs in start until end }
            } else lines += corrected(heard.subList(p.from, p.to), lyricsOf(p.song), heard.getOrNull(p.to)?.timeMs ?: durationMs)
            at = if (alone) heard.size else p.to
        }
        for (h in heard.subList(at, heard.size)) lines += LyricLine(h.timeMs, h.text)
        return Hearsay(lines.sortedBy { it.timeMs }, parts.size == 1 && parts[0].offset != null, parts.map { it.song }.distinctBy { Titles.normalize(it.title) })
    }

    private class Part(val from: Int, val to: Int, val song: Candidate, val offset: Long?)

    /**
     * Décalage entre des paroles minutées et l'enregistrement, avec le nombre de phrases qui le confirment.
     * Chaque phrase vote pour tous ses emplacements possibles : un refrain répété ne trompe pas, seul le vrai décalage rassemble.
     */
    private fun offset(heard: List<Heard>, lrc: List<LyricLine>): Pair<Long, Int>? {
        val sung = lrc.filter { it.text.isNotBlank() }
        val flat = sung.flatMapIndexed { i, l -> words(l.text).map { it to i } }
        val starts = IntArray(sung.size) { i -> flat.indexOfFirst { it.second == i } }
        val votes = ArrayList<Pair<Int, Long>>()
        for ((h, x) in heard.withIndex()) {
            val w = words(x.text)
            if (w.size < 3) continue
            for ((i, s) in starts.withIndex()) if (s >= 0 && same(w, flat.subList(s, minOf(s + w.size, flat.size)).map { it.first }) >= .6) votes += h to x.timeMs - sung[i].timeMs
        }
        val voters = votes.map { it.first }.toSet().size
        val best = votes.map { it.second }.distinct().map { o -> votes.filter { abs(it.second - o) < CLOSE_MS } }.maxByOrNull { v -> v.map { it.first }.toSet().size } ?: return null
        val agree = best.map { it.first }.toSet().size
        if (agree < 4 || agree < voters * .6) return null
        val middle = best.map { it.second }.sorted()[best.size / 2]
        return (if (abs(middle) < 400) 0L else middle) to agree
    }

    /** Autre version que celle de la base : on garde les instants entendus et l'on reprend le vrai texte. */
    private fun corrected(heard: List<Heard>, lyrics: List<String>, endMs: Long): List<LyricLine> {
        val flat = lyrics.flatMapIndexed { i, l -> words(l).map { it to i } }
        val size = flat.groupingBy { it.second }.eachCount()
        val out = ArrayList<LyricLine>()
        var next = 0
        var last = -1
        for ((i, h) in heard.withIndex()) {
            val w = words(h.text)
            var at = -1
            var top = .5
            for (s in 0..flat.size - minOf(w.size, flat.size)) {
                val v = same(w, flat.subList(s, minOf(s + w.size, flat.size)).map { it.first }) + if (s in next - 2..next + 2) .15 else 0.0
                if (v > top) { top = v; at = s }
            }
            if (at < 0) { out += LyricLine(h.timeMs, h.text); last = -1; continue }
            val length = (heard.getOrNull(i + 1)?.timeMs ?: endMs).minus(h.timeMs).coerceIn(500, 500L * w.size + 500)
            val window = flat.subList(at, minOf(at + w.size, flat.size))
            val rows = window.groupingBy { it.second }.eachCount().filter { (line, n) -> n * 2 >= size.getValue(line) }.keys
            if (rows.isEmpty() && window.first().second != last) { out += LyricLine(h.timeMs, h.text); last = -1 }
            for (line in rows) {
                val first = window.indexOfFirst { it.second == line }
                // La fin d'une ligne déjà affichée n'en commence pas une nouvelle.
                if (line == last && first == 0 && (at > 0 && flat[at - 1].second == line)) continue
                out += LyricLine(h.timeMs + length * first / window.size, lyrics[line]); last = line
            }
            next = at + w.size
        }
        return out
    }

    /** Mots communs dans le même ordre, rapportés à la plus longue des deux suites. */
    private fun same(a: List<String>, b: List<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var prev = IntArray(b.size + 1)
        for (x in a) {
            val cur = IntArray(b.size + 1)
            for (j in 1..b.size) cur[j] = if (x == b[j - 1]) prev[j - 1] + 1 else maxOf(prev[j], cur[j - 1])
            prev = cur
        }
        return prev[b.size].toDouble() / maxOf(a.size, b.size)
    }
}
