package com.lyricpilote.app

import com.lyricpilote.app.core.*
import org.junit.Assert.*
import org.junit.Test

class SortTest {
    private fun names(vararg songs: Pair<String, String>) = Artists.of(songs.toList()).map { l -> l.map { it.name } }

    @Test fun `artistes seuls ou a plusieurs`() {
        assertEquals(listOf(listOf("Forrest Frank"), listOf("Forrest Frank", "JVKE"), listOf("Forrest Frank", "LOST & FOUND", "ZVC"), listOf("Forrest Frank", "Hulvey"), listOf("Earth, Wind & Fire".substringBefore(","), "Wind & Fire")),
            names("ALIVE" to "Forrest Frank", "a" to "FORREST FRANK & JVKE", "b" to "Forrest Frank, LOST & FOUND, ZVC", "ALL I NEED (feat. Hulvey)" to "Forrest Frank", "c" to "Earth, Wind & Fire"))
        assertEquals(listOf(listOf("Tyler, The Creator")), names("x" to "Tyler, The Creator"))
        assertEquals(listOf(listOf("Simon & Garfunkel")), names("x" to "Simon & Garfunkel"))
    }

    @Test fun `albums retrouves sans les compilations`() {
        fun s(k: String, tag: String, vararg seen: String) = ToSort(k, k, "Forrest Frank", tag, seen.toList())
        val r = Albums.choose(listOf(s("SUNSHINE", "CHILD OF GOD"), s("GOOD DAY", "", "ALWAYS - Single", "GOOD DAY", "Forrest Frank Songs", "Platinum Pop", "CHILD OF GOD (DELUXE)"),
            s("Lately", "", "Nostalgia Pack", "null", "Forest Frank"), s("Sunday", "", "Nostalgia Pack", "null", "Forest Frank"), s("seul", "", "Un album")))
        assertEquals(mapOf("GOOD DAY" to "CHILD OF GOD", "Lately" to "Nostalgia Pack", "Sunday" to "Nostalgia Pack"), r)
    }

    @Test fun `le nom de la chaine n'est ni l'artiste ni le titre`() {
        fun p(t: String, a: String) = Titles.parse(t, a).let { it.artist to it.title }
        assertEquals("Forrest Frank" to "SELAH", p("Forrest Frank - SELAH (Lyrics)", "BagOnly"))
        assertEquals("Forrest Frank" to "LOW KEY", p("Forrest Frank - LOW KEY (Lyrics) | BangersOnly", "BangersOnly"))
        assertEquals("Forrest Frank" to "SELAH", p("Forrest Frank - SELAH - BagOnly", "BagOnly"))
        assertEquals("" to "SELAH", p("SELAH | BagOnly", "BagOnly"))
        assertEquals("" to "SELAH", p("SELAH - 7clouds Lyrics", "7clouds Lyrics"))
        assertEquals("Forrest Frank" to "SUNSHINE", p("SUNSHINE - Forrest Frank", "Forrest Frank"))
        assertEquals("Forrest Frank" to "ALIVE", p("ALIVE", "Forrest Frank - Topic"))
        assertEquals("Forrest Frank" to "HOME - Live", p("Forrest Frank - HOME - Live", "Forrest Frank"))
        assertEquals("Roxy Music" to "Avalon", p("Avalon", "Roxy Music"))
    }
}
