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
