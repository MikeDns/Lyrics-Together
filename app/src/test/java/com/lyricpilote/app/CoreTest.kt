package com.lyricpilote.app

import com.lyricpilote.app.core.*
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private fun name(t: String, a: String) = Titles.parse(t, a).let { it.title to it.artist }

    @Test fun `titres YouTube reels`() {
        assertEquals("GOOD DAY" to "Forrest Frank", name("Forrest Frank - GOOD DAY (Lyrics)", "BagOnly"))
        assertEquals("ALIVE" to "Forrest Frank", name("ALIVE", "Forrest Frank"))
        assertEquals("THANKFUL" to "Forrest Frank", name("Forrest Frank - THANKFUL (Lyrics) \"i got a roof and a bed\"", "BagOnly"))
        assertEquals("Jesus Paid It All (Worthy of The Price)" to "Forrest Frank", name("Forrest Frank - Jesus Paid It All (Worthy of The Price)", "Forrest Frank"))
        assertEquals("GOD IS GOOD (LOFI)" to "Forrest Frank", name("GOD IS GOOD (LOFI)", "Forrest Frank"))
        assertEquals("Titre" to "", name("Titre [10n4fie2mC8]", "<unknown>"))
        assertEquals("GO! GO! GO!", Titles.searchable(name("Forrest Frank - GO! GO! GO! (feat. KB & Lecrae) (Official Lyric Video)", "x").first))
        assertEquals("NO L's", Titles.searchable("NO L' s"))
        assertEquals("Fly Away", Titles.searchable(name("Forrest Frank - Fly Away w/ Hulvey (Official Audio)", "x").first))
    }

    @Test fun `lecture et ecriture LRC`() {
        val l = Lrc.parse("[ar:x]\n[00:01.50]un\n[00:10.05][00:20]deux\n\nsans temps")
        assertEquals(listOf(1500L, 10050L, 20000L), l.map { it.timeMs })
        assertEquals("deux", l[2].text)
        assertEquals("[00:02.00]un", Lrc.format(l.take(1), 500))
        assertEquals("[00:00.00]un", Lrc.format(l.take(1), -5000))
        assertEquals(l, Lrc.parse(Lrc.format(l)))
        assertEquals(500L, Lrc.parse("[offset:1000]\n[00:01.50]un")[0].timeMs)
        assertTrue(Lrc.parse("juste du texte\n(et) voila").isEmpty())
    }

    @Test fun `ligne active avec decalage`() {
        val l = Lrc.parse("[00:01.00]a\n[00:02.00]b\n[00:03.00]c")
        assertEquals(-1, Lrc.activeIndex(l, 999, 0)); assertEquals(0, Lrc.activeIndex(l, 1000, 0))
        assertEquals(2, Lrc.activeIndex(l, 99_000, 0)); assertEquals(0, Lrc.activeIndex(l, 2500, 1000))
        assertEquals(-1, Lrc.activeIndex(emptyList(), 5, 0))
    }

    private val lrc = "[00:01.00]a\n[00:02.00]b\n[00:03.00]c\n[00:04.00]d"
    private fun c(t: String, a: String, d: Long, s: String? = lrc, p: String? = "a", i: Boolean = false) = Candidate(d, t, a, d, s, p, i)

    @Test fun `choix par duree la plus proche`() {
        val m = Matcher.choose(SongName("ALIVE", "Forrest Frank"), 181_375, listOf(c("ALIVE", "Forrest Frank", 200_000), c("Alive", "forrest frank", 181_000)))
        assertEquals(181_000L, (m as Match.Synced).candidate.durationMs); assertFalse(m.estimated); assertEquals(0L, m.offsetMs)
    }

    @Test fun `clip avec intro, calage estime`() {
        val s = SongName("CHRISTMAS MORNING", "Forrest Frank & JVKE")
        val m = Matcher.choose(s, 132_726, listOf(c("CHRISTMAS MORNING", "JVKE", 131_000))) as Match.Synced
        assertTrue(m.estimated); assertEquals(1294L, m.offsetMs)
        val court = Matcher.choose(s, 131_000, listOf(c("CHRISTMAS MORNING", "JVKE", 133_000))) as Match.Synced
        assertTrue(court.estimated); assertEquals(0L, court.offsetMs)
    }

    @Test fun `refuse un autre artiste, une autre version ou une duree trop differente`() {
        val s = SongName("HOME", "Forrest Frank")
        assertEquals(Match.None, Matcher.choose(s, 185_000, listOf(c("HOME", "Edward Sharpe", 185_000))))
        assertEquals(Match.None, Matcher.choose(s, 185_000, listOf(c("HOME (Remix)", "Forrest Frank", 185_000))))
        assertTrue(Matcher.choose(s, 185_000, listOf(c("HOME", "Forrest Frank", 220_000))) is Match.Plain)
        assertEquals(Match.Instrumental, Matcher.choose(s, 185_000, listOf(c("HOME", "Forrest Frank", 185_000, null, null, true))))
    }

    @Test fun `fiche qui contient artiste et titre`() {
        val s = SongName("SOS", "Forrest Frank & Dawn Patrol")
        assertTrue(Matcher.choose(s, 169_367, listOf(c("Forrest Frank & Dawn Patrol - SOS (Lyrics)", "Forrest Frank", 169_000))) is Match.Synced)
        assertTrue(Matcher.choose(SongName("NO L' s", "Forrest Frank"), 147_819, listOf(c("NO L's", "Forrest Frank", 147_720))) is Match.Synced)
    }
}
