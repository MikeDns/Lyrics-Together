package com.lyricpilote.app

import com.lyricpilote.app.core.Heard
import com.lyricpilote.app.core.Hearing
import com.lyricpilote.app.data.LrcLib
import com.lyricpilote.app.listen.Engine
import com.lyricpilote.app.listen.Slicer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Le vrai moteur, du son aux paroles, à la demande : LYRIC_ENGINE=modèle:son, où le son est en mono, 44,1 kHz, flottant.
 * Il faut ecoute.c compilé pour l'ordinateur et son dossier dans LYRIC_ENGINE_LIB. Le résultat va dans build/ecoute.txt.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class EngineTest {
    @Test fun `du son aux paroles`() = runBlocking {
        val at = System.getenv("LYRIC_ENGINE"); assumeTrue(at != null)
        val (model, sound) = at!!.split(":").map(::File)
        assertTrue(Engine.available)
        val samples = ByteBuffer.wrap(sound.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val ms = samples.remaining() * 1000L / RATE
        val heard = ArrayList<Heard>()
        val t = System.nanoTime()
        Engine(model).use { e ->
            val slicer = Slicer(RATE) { b, n, start -> heard += e.listen(b, n, RATE, start) }
            while (samples.hasRemaining()) slicer.add(samples.get())
            slicer.end()
        }
        val took = (System.nanoTime() - t) / 1_000_000
        val clean = Hearing.clean(heard)
        val found = Hearing.recognize(clean, ms, emptyList()) { LrcLib().search(it) }
        File("build/ecoute.txt").writeText("son $ms ms, calcul $took ms\nentendu :\n${clean.joinToString("\n") { "${it.timeMs} ${it.text}" }}\n" +
            "reconnu : ${found.songs.map { "${it.title} / ${it.artist}" }}, sûr ${found.sure}\n${found.lines.joinToString("\n") { "${it.timeMs} ${it.text}" }}\n")
        assertTrue(clean.isNotEmpty() && clean.zipWithNext().all { (a, b) -> a.timeMs <= b.timeMs })
    }

    private companion object { const val RATE = 44_100 }
}
