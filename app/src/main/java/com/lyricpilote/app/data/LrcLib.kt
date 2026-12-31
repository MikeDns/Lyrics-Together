package com.lyricpilote.app.data

import com.lyricpilote.app.BuildConfig
import com.lyricpilote.app.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Client de lrclib.net, base libre de paroles synchronisées. Seuls le titre et l'artiste sont envoyés. */
class LrcLib(private val base: String = "https://lrclib.net") {

    suspend fun find(song: SongName, durationMs: Long): Match {
        val title = Titles.searchable(song.title)
        val seen = LinkedHashMap<Long, Candidate>()
        var best: Match = Match.None
        val artist = Titles.mainArtist(song.artist)
        val queries = buildList {
            if (artist.isNotEmpty()) add(mapOf("track_name" to title, "artist_name" to artist))
            add(mapOf("q" to "$artist $title".trim()))
        }
        for (q in queries) {
            request(q).forEach { seen[it.id] = it }
            best = Matcher.choose(song, durationMs, seen.values.toList())
            if (best is Match.Synced && !best.estimated) break
        }
        return best
    }

    /** Albums cités pour ce titre, à une durée voisine et chez le même artiste. */
    suspend fun albums(song: SongName, durationMs: Long): List<String> {
        val artist = Titles.mainArtist(song.artist)
        if (artist.isEmpty()) return emptyList()
        val wanted = Titles.normalize(artist)
        return request(mapOf("track_name" to Titles.searchable(song.title), "artist_name" to artist))
            .filter { wanted in Titles.normalize(it.artist) && kotlin.math.abs(it.durationMs - durationMs) < 12_000 }
            .map { it.album }.filter { it.isNotBlank() }
    }

    suspend fun search(text: String): List<Candidate> = request(mapOf("q" to text))

    private suspend fun request(params: Map<String, String>): List<Candidate> {
        val query = params.entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
        repeat(3) { attempt ->
            val (code, body) = get("$base/api/search?$query")
            when {
                code == 200 -> return parse(body)
                code == 429 || code >= 500 -> delay(2_000L * (attempt + 1))
                else -> throw IOException("Réponse $code")
            }
        }
        throw IOException("Service surchargé")
    }

    private suspend fun get(url: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 25_000
            c.setRequestProperty("User-Agent", "LyricPilote/${BuildConfig.VERSION_NAME}")
            val code = c.responseCode
            code to if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else ""
        } finally {
            c.disconnect()
        }
    }

    private fun parse(body: String): List<Candidate> = try {
        val a = JSONArray(body)
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            fun text(k: String) = if (it.isNull(k)) null else it.optString(k).ifBlank { null }
            Candidate(it.getLong("id"), text("trackName").orEmpty(), text("artistName").orEmpty(),
                (it.optDouble("duration", 0.0).takeIf { d -> d.isFinite() } ?: 0.0).times(1000).toLong(),
                text("syncedLyrics"), text("plainLyrics"), it.optBoolean("instrumental"), text("albumName").orEmpty())
        }
    } catch (e: org.json.JSONException) {
        throw IOException("Réponse illisible", e)
    }
}
