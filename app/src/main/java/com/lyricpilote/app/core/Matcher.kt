package com.lyricpilote.app.core

import kotlin.math.abs

data class Candidate(
    val id: Long, val title: String, val artist: String, val durationMs: Long,
    val synced: String?, val plain: String?, val instrumental: Boolean, val album: String = "",
)

sealed interface Match {
    /** [estimated] : la durée diffère, le calage est à vérifier à l'oreille. */
    data class Synced(val candidate: Candidate, val offsetMs: Long, val estimated: Boolean) : Match
    data class Plain(val candidate: Candidate) : Match
    data object Instrumental : Match
    data object None : Match
}

object Matcher {
    private const val EXACT_MS = 1_200L
    /** Un clip peut avoir une longue intro : mieux vaut un calage à vérifier que pas de calage. */
    private const val FAR_MS = 20_000L
    private val variant =
        Regex("\\b(remix|lo-?fi|stripped|acoustic|live|sped|slowed|instrumental|version|reprise|demo)\\b", RegexOption.IGNORE_CASE)

    fun choose(song: SongName, durationMs: Long, candidates: List<Candidate>): Match {
        val same = candidates.filter { isSameSong(song, it) }
        fun gap(c: Candidate) = abs(c.durationMs - durationMs)
        val synced = same.filter { Lrc.parse(it.synced.orEmpty()).size >= 4 }.minByOrNull(::gap)
        if (synced != null && gap(synced) <= FAR_MS) {
            val extra = durationMs - synced.durationMs
            // Un clip plus long que le titre commence en général par une courte intro. Sur les morceaux
            // mesurés à l'oreille, le décalage valait environ les trois quarts de l'écart de durée.
            val offset = if (extra > EXACT_MS) extra * 3 / 4 else 0L
            return Match.Synced(synced, offset, estimated = gap(synced) > EXACT_MS)
        }
        val plain = same.filter { !it.plain.isNullOrBlank() }.minByOrNull(::gap)
        return when {
            plain != null -> Match.Plain(plain)
            same.any { it.instrumental } -> Match.Instrumental
            else -> Match.None
        }
    }

    /** Du plus au moins vraisemblable, pour le choix à la main. */
    fun rank(song: SongName, durationMs: Long, candidates: List<Candidate>): List<Candidate> =
        candidates.filter { !it.synced.isNullOrBlank() || !it.plain.isNullOrBlank() }
            .sortedWith(compareByDescending<Candidate> { isSameSong(song, it) }
                .thenByDescending { !it.synced.isNullOrBlank() }
                .thenBy { abs(it.durationMs - durationMs) })

    private fun isSameSong(song: SongName, c: Candidate): Boolean {
        // Certaines fiches contiennent « Artiste - Titre » dans le titre.
        val parsed = Titles.parse(c.title, c.artist)
        val a = Titles.normalize(Titles.searchable(song.title))
        val b = Titles.normalize(Titles.searchable(parsed.title))
        if (similarity(a, b) < .85) return false
        if (variants(song.title) != variants(parsed.title)) return false
        val artist = Titles.normalize(Titles.mainArtist(song.artist))
        val credited = Titles.normalize(c.artist + parsed.artist)
        if (artist.isEmpty() || credited.isEmpty()) return artist.isEmpty()
        // Les invités comptent : « JVKE & Forrest Frank » peut être crédité à l'un ou à l'autre.
        return song.artist.split(Regex("[,;/&]")).map { Titles.normalize(Titles.mainArtist(it)) }
            .any { it.length >= 3 && it in credited } || artist in credited
    }

    private fun variants(t: String) = variant.findAll(t).map { it.value.lowercase().replace("-", "") }.toSet()

    fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(
                prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return 1.0 - prev[b.length].toDouble() / maxOf(a.length, b.length)
    }
}
