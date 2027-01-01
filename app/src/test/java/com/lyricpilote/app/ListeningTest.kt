package com.lyricpilote.app

import com.lyricpilote.app.listen.Listening
import com.lyricpilote.app.listen.Outcome
import com.lyricpilote.app.listen.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ListeningTest {
    @Test fun `l'avancement se dit en clair`() {
        assertEquals("Connexion", Listening(Step.DOWNLOAD, 0f, 0, 3, size = 375_000_000).detail)
        assertFalse(Listening(Step.DOWNLOAD, 0f, 0, 3).measured)
        assertEquals("187 sur 375 Mo, moins d'une minute", Listening(Step.DOWNLOAD, .5f, 0, 3, size = 375_000_000, leftMs = 50_000).detail)
        assertEquals("50 %, encore 2 min environ, morceau 2 sur 3", Listening(Step.LISTEN, .5f, 1, 3, leftMs = 100_000).detail)
        assertEquals("Presque fini", Listening(Step.SEARCH, 1f, 0, 1, leftMs = 1).detail)
    }
    @Test fun `la fin aussi`() {
        assertEquals("1 morceau sur 3 a maintenant ses paroles.", Outcome.of(3, 1, 0).detail)
        assertEquals("11 morceaux sur 30 ont maintenant leurs paroles.", Outcome.of(30, 11, 0).detail)
        assertEquals("Écoute impossible", Outcome.of(1, 0, 1).title)
    }
}
