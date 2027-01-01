package com.lyricpilote.app

import com.lyricpilote.app.core.*
import com.lyricpilote.app.data.LrcLib
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Chansons inventées : aucune parole réelle n'entre dans le dépôt. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HearingTest {
    private val harbour = listOf("Le phare de Quiberon veille sur la jetée", "Les bateaux rentrent quand la brume descend", "Ma lanterne danse au bout du quai",
        "Lanterne de novembre éclaire encore le port", "Lanterne de novembre ramène les marins", "Demain nous irons pêcher derrière les rochers",
        "Les mouettes se moquent de nos vieux chapeaux", "Lanterne de novembre éclaire encore le port", "Lanterne de novembre ramène les marins", "Et la marée emporte nos chansons fatiguées")
    private val garden = listOf("Seven yellow bicycles leaning on the wall", "Grandmother counts the apples while the kettle sings", "Bicycle garden where the summer never closes",
        "Bicycle garden keep the gate unlocked for me", "Tuesday paints the window with a tired little brush", "Bicycle garden where the summer never closes", "Bicycle garden keep the gate unlocked for me", "Nobody remembers who planted the old radio")
    private fun lrc(l: List<String>, every: Long = 6000) = Lrc.format(l.mapIndexed { i, t -> LyricLine(10_000 + i * every, t) })
    private fun song(id: Long, title: String, l: List<String>, ms: Long = 80_000, synced: Boolean = true) = Candidate(id, title, "Groupe $id", ms, if (synced) lrc(l) else null, l.joinToString("\n"), false)
    private fun heard(l: List<String>, shift: Long = 0, every: Long = 6000) = l.mapIndexed { i, t -> Heard(10_000 + shift + i * every, t) }
    private val base = listOf(song(1, "Lanterne de novembre", harbour), song(2, "Bicycle garden", garden), song(3, "Lanterne", listOf("Une autre lanterne brûle dans une autre ville", "Et personne ne connaît le chemin du retour")))
    private val asked = mutableListOf<String>()
    private fun run(h: List<Heard>, ms: Long = 80_000, songs: List<Candidate> = base) = runBlocking {
        Hearing.recognize(h, ms, emptyList()) { q -> asked += q; songs.filter { c -> Hearing.words(q).all { it in Hearing.words(c.title) } } }
    }

    @Test fun `un refrain retrouve la chanson et son decalage`() {
        val r = run(heard(harbour, 4_200))
        assertEquals(listOf(1L), r.songs.map { it.id }); assertTrue(r.sure)
        assertEquals(harbour, r.lines.map { it.text }); assertEquals(14_200L, r.lines[0].timeMs)
        assertTrue("$asked", asked.size <= 8)
    }

    @Test fun `des mots mal entendus ne trompent pas`() {
        val r = run(heard(harbour.mapIndexed { i, l -> if (i % 3 == 1) l.replace("brume", "plume").replace("marins", "matin") else l }))
        assertEquals(1L, r.songs.single().id); assertEquals(harbour, r.lines.map { it.text }); assertEquals(10_000L, r.lines[0].timeMs)
    }

    @Test fun `deux chants dans un seul fichier`() {
        val r = run(heard(harbour) + heard(garden, 70_000), 160_000)
        assertEquals(listOf(1L, 2L), r.songs.map { it.id }); assertFalse(r.sure)
        assertEquals(harbour + garden, r.lines.map { it.text })
        assertEquals(80_000L, r.lines.first { it.text == garden[0] }.timeMs)
    }

    /** Dix-huit chants de mots inventés, enchaînés sur plus d'une heure, avec une coupure de réseau au passage. */
    @Test fun `une longue playlist retrouve chaque chant`() {
        val r = java.util.Random(7); val syl = listOf("ba", "ko", "ri", "mu", "ten", "sol", "fa", "vi", "lor", "qua", "pe", "zan")
        fun word() = (0..2).joinToString("") { syl[r.nextInt(syl.size)] }
        val all = (1..18L).map { n ->
            val title = "${word()} ${word()}"; val refrain = listOf("$title ${word()} ${word()}", "$title ${word()} ${word()} ${word()}")
            fun verse() = List(6) { List(5) { word() }.joinToString(" ") }
            Triple(n, title, verse() + refrain + verse() + refrain + verse() + refrain + refrain)
        }
        val songs = all.map { (n, t, l) -> song(n, t, l, 220_000) }
        val h = all.flatMapIndexed { i, (_, _, l) -> l.mapIndexed { j, t -> Heard(i * 220_000L + 10_000 + j * 8_000, t) } }
        var n = 0
        val found = runBlocking { Hearing.recognize(h, 18 * 220_000L, listOf("Chill playlist")) { q ->
            if (++n == 5) throw java.io.IOException("coupure")
            songs.filter { c -> Hearing.words(q).all { it in Hearing.words(c.title) } }
        } }
        assertEquals((1..18L).toList(), found.songs.map { it.id })
        assertTrue("$n recherches", n < 160)
    }

    @Test fun `une version plus lente garde les instants entendus et le vrai texte`() {
        val h = heard(harbour.map { it.replace("danse", "dense") }, every = 9_000)
        val r = run(h, 110_000)
        assertFalse(r.sure); assertEquals(harbour, r.lines.map { it.text }); assertEquals(h.map { it.timeMs }, r.lines.map { it.timeMs })
    }

    @Test fun `un texte sans minutage prend les instants entendus`() {
        val r = run(heard(garden), songs = listOf(song(2, "Bicycle garden", garden, synced = false)))
        assertFalse(r.sure); assertEquals(garden, r.lines.map { it.text }); assertEquals(16_000L, r.lines[1].timeMs)
    }

    @Test fun `un titre proche mais un autre texte n'est pas retenu`() {
        val h = heard(harbour); val r = run(h, songs = listOf(base[2]))
        assertTrue(r.songs.isEmpty()); assertFalse(r.sure); assertEquals(h.map { it.text }, r.lines.map { it.text })
    }

    @Test fun `la musique seule et les boucles sont ecartees`() {
        val r = Hearing.clean(listOf(Heard(0, "[Musique]"), Heard(1000, "♪♪♪"), Heard(2000, "Sous-titres réalisés par la communauté d'Amara.org"), Heard(3000, "ta ta ta ta ta ta ta ta ta"), Heard(4000, " (Chœur) Bonjour le port ")))
        assertEquals(listOf(Heard(4300, "Bonjour le port")), r)
    }

    /** Vérification réelle, à la demande : LYRIC_HEARD=transcriptions JSON ; le résultat va dans build/entendu.txt. */
    @Test fun `vraies transcriptions`() = runBlocking {
        val f = System.getenv("LYRIC_HEARD"); assumeTrue(f != null)
        val rows = org.json.JSONArray(File(f!!).readText()); val api = LrcLib(); val out = StringBuilder()
        for (i in 0 until rows.length()) {
            val r = rows.getJSONObject(i); val s = r.getJSONArray("segs")
            val h = Hearing.clean((0 until s.length()).map { s.getJSONArray(it) }.map { Heard((it.getDouble(0) * 1000).toLong(), it.getString(1)) })
            var n = 0; val t = System.nanoTime(); val found = Hearing.recognize(h, r.getLong("dur"), emptyList()) { n++; api.search(it) }
            out.appendLine("${r.getString("name")} | demandes $n, ${(System.nanoTime() - t) / 1_000_000_000} s | sûr ${found.sure} | ${found.songs.map { "${it.title} / ${it.artist} ${"%.2f".format(Hearing.likeness(h, it.plain ?: it.synced!!))}" }} | ${h.size} -> ${found.lines.size} lignes, début ${h.firstOrNull()?.timeMs} ${found.lines.firstOrNull()?.timeMs}\n    ${Hearing.queries(h)}")
        }
        File("build/entendu.txt").writeText(out.toString())
    }
}
