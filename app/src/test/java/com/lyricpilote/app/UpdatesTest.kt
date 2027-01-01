package com.lyricpilote.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.lyricpilote.app.core.Rules
import com.lyricpilote.app.core.Titles
import com.lyricpilote.app.data.Release
import com.lyricpilote.app.data.Updates
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdatesTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer().apply { start() }
    private val updates = Updates(app, server.url("/api").toString(), server.url("/regles").toString(), server.url("/toutes").toString())
    private fun reply(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    @After fun end() { server.shutdown(); Rules.current = Rules() }

    @Test fun `compare les versions`() {
        assertTrue(Updates.isNewer("0.10.0", "0.9.9")); assertTrue(Updates.isNewer("1.0", "0.9.9")); assertFalse(Updates.isNewer("0.3.0", "0.3.0"))
        assertFalse(Updates.isNewer("0.2.9", "0.3")); assertFalse(Updates.isNewer("0.4.0-essai", "0.3.0")); assertFalse(Updates.isNewer("bidon", "0.1"))
    }

    @Test fun `une version d'essai seulement si on la demande`() = runBlocking {
        fun json(tag: String, trial: Boolean, draft: Boolean = false) = """{"tag_name":"$tag","prerelease":$trial,"draft":$draft,"assets":[{"name":"x.apk","browser_download_url":"u","size":9,"digest":"sha256:${"a".repeat(64)}"}]}"""
        reply("[${json("v99.3.0", false, true)},${json("v99.2.0-essai", true)},${json("v99.1.0", false)}]")
        updates.latest(true)!!.let { assertEquals("99.2.0", it.version); assertTrue(it.trial) }
        assertEquals("/toutes", server.takeRequest().path)
        reply("[${json("v99.2.0-essai", true)},${json("v99.2.0", false)}]"); assertFalse("la stable d'abord", updates.latest(true)!!.trial)
        reply(json("v99.1.0", false)); assertEquals("99.1.0", updates.latest()!!.version)
        reply("[]"); assertNull(updates.latest(true))
    }

    @Test fun `trouve la derniere version`() = runBlocking {
        val sha = "a".repeat(64)
        fun json(tag: String, digest: String) = """{"tag_name":"$tag","assets":[{"name":"x.sha256","browser_download_url":"u","size":1},{"name":"x.apk","browser_download_url":"http://y/x.apk","size":9,"digest":"$digest"}]}"""
        reply(json("v99.0.0", "sha256:$sha")); assertEquals(Release("99.0.0", "http://y/x.apk", sha, 9), updates.latest())
        reply(json("v0.0.1", "sha256:$sha")); assertNull(updates.latest())
        reply(json("v99.0.0", "")); assertNull("sans empreinte, on n'installe pas", updates.latest())
        reply("", 404); assertNull(updates.latest())
        reply("<html>"); assertThrows(IOException::class.java) { runBlocking { updates.latest() } }; Unit
    }

    @Test fun `refuse un fichier abime`() = runBlocking {
        val data = ByteArray(200_000) { it.toByte() }
        val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        val url = server.url("/apk").toString()
        fun send(b: ByteArray) = server.enqueue(MockResponse().setBody(Buffer().write(b)))
        send(data); assertArrayEquals(data, updates.download(Release("9", url, sha, data.size.toLong())) {}.readBytes())
        send(data.copyOf().also { it[7] = 0 }); assertThrows(IOException::class.java) { runBlocking { updates.download(Release("9", url, sha, data.size.toLong())) {} } }
        send(data); assertThrows(IOException::class.java) { runBlocking { updates.download(Release("9", url, sha, 100)) {} } }; Unit
    }

    @Test fun `les regles arrivent sans reinstaller`() = runBlocking {
        fun json(v: Int, chaine: String) = """{"version":$v,"bruit":["official","karaoke"],"chaines":["$chaine"],"compilations":["hits"]}"""
        reply(json(2, "Zic+")); assertTrue(updates.refreshRules())
        assertEquals("SELAH", Titles.parse("SELAH (Karaoke)", "x").title)
        reply(json(1, "vieux")); assertFalse(updates.refreshRules())
        reply("{}"); assertFalse(updates.refreshRules())
        reply(json(9, "")); assertFalse("un mot vide effacerait tout", updates.refreshRules())
        assertEquals(2, Rules.current.version)
        Rules.current = Rules(); updates.loadRules(); assertEquals(2, Rules.current.version)
    }

    @Test fun `le fichier publie est identique aux regles integrees`() {
        val published = Updates.parseRules(File("../regles.json").readText())!!
        if (published.version == Rules().version) assertEquals(Rules(), published)
    }
}
