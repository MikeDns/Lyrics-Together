package com.lyricpilote.app

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.lyricpilote.app.core.*
import com.lyricpilote.app.data.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val track = Track(1, Uri.EMPTY, "Morceau.m4a", "Morceau", "Artiste", 100_000)
    private val server = MockWebServer()
    private fun serve(code: () -> Int, body: String = "[]"): LrcLib {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(code()).setBody(body)
        }
        server.start(); return LrcLib(server.url("/").toString().trimEnd('/'))
    }
    @After fun stop() = server.shutdown()
    private val json = """[{"id":7,"trackName":"Morceau","artistName":"Artiste","duration":100.2,"instrumental":false,"plainLyrics":"a","syncedLyrics":"[00:01.00]a\n[00:02.00]b\n[00:03.00]c\n[00:04.00]d"}]"""

    @Test fun `trouve, enregistre et relit`() = runBlocking {
        val repo = LyricsRepository(LyricsStore(app), LyricsFolder(app), serve({ 200 }, json))
        assertNull(repo.local(track))
        assertEquals(LyricsKind.SYNCED, repo.fetch(track).kind)
        val again = repo.local(track)!!
        assertEquals(4, again.lines.size)
        repo.save(track, again.copy(offsetMs = -750, source = LyricsSource.MANUAL))
        assertEquals(-750L, LyricsStore(app).read(track.key)!!.offsetMs)
    }

    @Test fun `panne reseau jamais confondue avec introuvable`() = runBlocking {
        val repo = LyricsRepository(LyricsStore(app), LyricsFolder(app), serve({ 400 }))
        try { repo.fetch(track); fail() } catch (_: IOException) {}
        assertNull(repo.local(track))
    }

    @Test fun `reessaie apres une limite de debit`() = runBlocking {
        var n = 0
        assertEquals(1, serve({ if (n++ == 0) 429 else 200 }, json).search("x").size)
    }

    private val verses = listOf("Trois valises rouges attendent sous la pendule", "Le train de minuit ne connaît plus nos noms", "Garde ma place près de la fenêtre froide", "Le matin sentira le café et la pluie", "Trois valises rouges voyagent sans billet")
    private val heard = verses.mapIndexed { i, v -> Heard(20_000L + i * 7_000, v) }

    @Test fun `l'ecoute cale un texte sans minutage`() = runBlocking {
        val repo = LyricsRepository(LyricsStore(app), LyricsFolder(app), serve({ 200 }))
        val doc = repo.fromHearing(track, heard, LyricsDoc(LyricsKind.PLAIN, LyricsSource.MANUAL, verses.joinToString("\n")))
        assertEquals(verses, doc.lines.map { it.text }); assertEquals(20_300L, doc.lines[0].timeMs); assertEquals(0, server.requestCount)
    }

    @Test fun `sans reseau il reste la transcription`() = runBlocking {
        val repo = LyricsRepository(LyricsStore(app), LyricsFolder(app), serve({ 400 }))
        val doc = repo.fromHearing(track, heard, null)
        assertEquals(verses, doc.lines.map { it.text }); assertTrue(doc.toCheck); assertEquals("", doc.about)
    }

    @Test fun `une ecoute sans voix n'efface rien et ne recommence pas`() = runBlocking {
        val repo = LyricsRepository(LyricsStore(app), LyricsFolder(app), serve({ 200 }))
        val none = repo.fromHearing(track, listOf(Heard(0, "[Musique]")), LyricsDoc(LyricsKind.NOT_FOUND, LyricsSource.ONLINE))
        assertEquals(LyricsKind.NOT_FOUND to LyricsSource.HEARD, none.kind to none.source)
        repo.save(track, none); assertEquals(none, repo.fetch(track))
        val kept = LyricsDoc(LyricsKind.SYNCED, LyricsSource.ONLINE, "[00:01.00]a", 500, true)
        assertEquals(kept.copy(source = LyricsSource.HEARD), repo.fromHearing(track, emptyList(), kept))
    }

    @Test fun `le modele reprend apres une coupure et refuse un fichier abime`() = runBlocking {
        val whole = ByteArray(5000) { (it % 251).toByte() }
        val sum = java.security.MessageDigest.getInstance("SHA-256").digest(whole).joinToString("") { "%02x".format(it) }
        val ranges = mutableListOf<String?>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val from = request.getHeader("Range").also { ranges += it }?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
                return MockResponse().setResponseCode(if (from > 0) 206 else 200).setBody(okio.Buffer().write(whole, from, whole.size - from))
            }
        }
        server.start()
        val models = com.lyricpilote.app.listen.Models(app, server.url("/").toString().trimEnd('/'))
        val m = com.lyricpilote.app.listen.Model.LIGHT
        fun piece(sha: String) = listOf(com.lyricpilote.app.listen.Piece("encoder", "x", 5000, sha))
        File(models.dir(m).apply { mkdirs() }, "encoder.part").writeBytes(whole.copyOf(2000))
        var last = 0f; models.download(m, piece(sum)) { last = it }
        assertArrayEquals(whole, File(models.dir(m), "encoder").readBytes()); assertEquals("bytes=2000-", ranges.single()); assertEquals(1f, last)
        models.delete()
        try { models.download(m, piece("0".repeat(64))) {}; fail() } catch (_: IOException) {}
        assertFalse(File(models.dir(m), "encoder").exists())
    }

    @Test fun `les passages se coupent dans un silence et couvrent tout`() {
        val rate = 1000; val cuts = mutableListOf<Pair<Int, Long>>()
        val s = com.lyricpilote.app.listen.Slicer(rate) { _, n, at -> cuts += n to at }
        for (i in 0 until 60_000) s.add(if (i in 24_000..24_600 || i in 48_000..48_600) 0f else .5f)
        s.end()
        assertEquals(3, cuts.size); assertTrue("$cuts", cuts[0].first in 24_000..24_600); assertEquals(60_000, cuts.sumOf { it.first })
        assertEquals(cuts[0].first.toLong(), cuts[1].second)
    }

    /** Vérification réelle, à la demande : LYRIC_LIVE=fichier JSON de morceaux. */
    @Test fun `vrais morceaux`() = runBlocking {
        val f = System.getenv("LYRIC_LIVE"); assumeTrue(f != null)
        val rows = org.json.JSONArray(File(f!!).readText()); val api = LrcLib(); val out = StringBuilder(); val count = HashMap<String, Int>()
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i); val s = Titles.parse(r.getString("title"), r.getString("artist"))
            val m = api.find(s, r.getLong("duration"))
            val label = when (m) { is Match.Synced -> if (m.estimated) "estime" else "synchro"; is Match.Plain -> "texte"; Match.Instrumental -> "instrumental"; Match.None -> "rien" }
            count.merge(label, 1, Int::plus)
            if (label != "synchro") out.appendLine("$label | ${s.artist} | ${s.title} | ${(m as? Match.Synced)?.offsetMs}")
        }
        File("build/reel.txt").writeText("$count\n$out")
    }
}
