package com.lyricpilote.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.lyricpilote.app.core.Candidate
import com.lyricpilote.app.core.Lrc
import com.lyricpilote.app.data.*
import com.lyricpilote.app.ui.*
import com.lyricpilote.app.listen.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Actions factices : notent les appels, ne touchent à rien. */
class FakeActions : Actions {
    val calls = mutableListOf<String>()
    private fun log(s: String) { calls += s }
    /** Pochettes inventées, larges comme une miniature YouTube ; l'album 3 n'en a pas. */
    override suspend fun artwork(track: Track, large: Boolean): Bitmap? = if (track.albumId == 3L) null else Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888).apply {
        val c = android.graphics.Canvas(this)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        fun hsv(h: Float, s: Float, v: Float) = android.graphics.Color.HSVToColor(floatArrayOf((h + 360) % 360, s, v))
        val hue = listOf(18f, 200f, 325f, 0f, 160f)[track.albumId.toInt() % 5]
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, 360f, hsv(hue + 210, .55f, .55f), hsv(hue, .7f, .98f), android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 640f, 360f, p); p.shader = null
        p.color = hsv(hue + 25, .25f, 1f); c.drawCircle(320f, 190f, 78f, p)
        for (k in 0..2) {
            p.color = hsv(hue + 200 + k * 12, .6f, .5f - k * .15f)
            val hill = android.graphics.Path().apply { moveTo(0f, 360f); var x = 0f; while (x <= 640f) { lineTo(x, 235f + k * 38 + 26 * kotlin.math.sin(x / (70f + k * 25) + k * 2 + hue)); x += 8 }; lineTo(640f, 360f); close() }
            c.drawPath(hill, p)
        }
    }
    override fun setQuery(text: String) = log("query $text"); override fun setSort(sort: Sort) = log("sort $sort"); override fun setFilter(filter: Filter) = log("filter $filter"); override fun open(page: Page?) = log("open $page")
    override fun play(track: Track, from: List<Track>) = log("play ${track.title} de ${from.size}"); override fun playAll(list: List<Track>, shuffle: Boolean) = log("tout ${list.size} $shuffle"); override fun togglePlay() = log("toggle")
    override fun next() = log("next"); override fun previous() = log("previous"); override fun seek(ms: Long) = log("seek $ms")
    override fun toggleShuffle() = log("shuffle"); override fun cycleRepeat() = log("repeat"); override fun expand(open: Boolean) = log("expand $open")
    override fun searchAgain() = log("again"); override fun shift(deltaMs: Long) = log("shift $deltaMs"); override fun resetShift() = log("reset")
    override fun confirmTiming() = log("confirm"); override fun searchChoices(text: String) = log("choices $text"); override fun closeChoices() = log("close")
    override fun pick(candidate: Candidate) = log("pick ${candidate.id}"); override fun paste(text: String) = log("paste $text")
    override fun saveForOtherPlayers() = log("export"); override fun startTiming() = log("timing"); override fun markLine() = log("mark")
    override fun undoLine() = log("undo"); override fun finishTiming() = log("finish"); override fun cancelTiming() = log("cancel")
    override fun listen(track: Track?, model: Model) = log("ecoute ${track?.title} $model"); override fun stopListening() = log("n'ecoute plus"); override fun deleteModel() = log("sans modele"); override fun setAutoListen(on: Boolean) = log("ecoute auto $on")
    override fun searchMissing() = log("missing"); override fun stopBatch() = log("stop"); override fun setAutoSearch(on: Boolean) = log("auto $on"); override fun messageShown() = log("shown")
    override fun setSpeed(speed: Float) = log("speed $speed"); override fun sleepIn(minutes: Int?) = log("sleep $minutes"); override fun sleepAtEnd() = log("sleep fin")
    override fun playNext(track: Track) = log("ensuite ${track.title}"); override fun enqueue(track: Track) = log("file ${track.title}"); override fun jumpTo(index: Int) = log("jump $index")
    override fun moveInQueue(from: Int, to: Int) = log("move $from $to"); override fun removeFromQueue(index: Int) = log("remove $index")
    override fun toggleFavorite(track: Track) = log("coeur ${track.title}"); override fun createPlaylist(name: String, first: Track?) = log("creer $name ${first?.title}")
    override fun renamePlaylist(id: Long, name: String) = log("renommer $id $name"); override fun deletePlaylist(id: Long) = log("supprimer $id")
    override fun addToPlaylist(id: Long, track: Track) = log("ajouter $id ${track.title}"); override fun removeFromPlaylist(id: Long, track: Track) = log("retirer $id ${track.title}")
    override fun setAutoUpdate(on: Boolean) = log("maj $on"); override fun setTrials(on: Boolean) = log("essais $on"); override fun checkUpdate() = log("verifier"); override fun installUpdate() = log("installer"); override fun laterUpdate() = log("plus tard"); override fun offerShown() { log("propose") }; override fun stopSharing() = log("ne partage plus"); override fun report(text: String) = log("signale $text"); override fun setLockLine(on: Boolean) = log("verrou $on"); override fun setLook(look: Look) = log("look ${look.mode} ${look.palette} ${look.black}"); override fun setTextSize(size: Int) = log("taille $size")
}

private val demo = """
[00:02.00]Le matin se lève sur la ville
[00:06.00]Je marche encore à demi endormi
[00:10.00]Une chanson me revient, tranquille
[00:14.00]Et tout le reste attend, ici
[00:18.00]Alors je chante un peu plus fort
[00:22.00]La rue répond, la rue s'accorde
[00:26.00]
[00:30.00]On avance, on avance encore
[00:34.00]Chaque pas trouve sa mesure""".trim()

internal fun tracks() = listOf("ALIVE" to "Forrest Frank", "CHRISTMAS MORNING" to "Forrest Frank & JVKE", "God is by My Side" to "Caleb Gordon",
    "GOOD DAY" to "Forrest Frank", "JUNE GLOOM" to "Forrest Frank, PARTY WAVE", "Lately" to "Forrest Frank, Forrest.", "LEMONADE" to "Forrest Frank & The Figs",
    "SUNSHINE" to "Forrest Frank", "this is what christmas feels like" to "Forrest Frank & JVKE", "WASTE SOME TIME" to "PARTY WAVE, Forrest Frank", "YAHWEH" to "Forrest Frank, PARTY WAVE")
    .mapIndexed { i, (t, a) -> Track(i.toLong(), Uri.EMPTY, "$t.m4a", t, a, 180_000L + i * 7000, if (i % 5 == 3) "" else "Album ${i % 5 + 1}", i % 5L, i, if (i < 8) "Music/Download Together" else "Download", i.toLong()) }

internal fun state(): UiState {
    val t = tracks()
    val s = t.associate { it.key to LyricStatus.SYNCED } + mapOf(t[1].key to LyricStatus.TO_CHECK, t[4].key to LyricStatus.PLAIN, t[9].key to LyricStatus.MISSING)
    return UiState(loading = false, tracks = t, statuses = s, current = t[0], playing = true, queueIndex = 0, queue = t.mapIndexed { i, x -> QueueItem(i, x, "${x.id}#1") },
        lists = Lists(listOf(t[0].key, t[7].key), listOf(Playlist(1, "Route du soir", listOf(t[5].key, t[6].key, t[7].key))), mapOf(t[0].key to 4)),
        lyrics = LyricsState.Ready(LyricsDoc(LyricsKind.SYNCED, LyricsSource.ONLINE, demo)))
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
abstract class ScreenBase {
    @get:Rule val rule = createComposeRule()
    protected val actions = FakeActions()
    protected val position = mutableLongStateOf(11_000)
    protected val ui = mutableStateOf(state())

    protected fun show(qualifiers: String, s: UiState, fontScale: Float = 1f) {
        RuntimeEnvironment.setQualifiers(qualifiers); RuntimeEnvironment.setFontScale(fontScale)
        ui.value = s
        rule.setContent { AppTheme(ui.value, actions) { App(ui.value, position, actions, Host(linkFolder = { actions.calls += "folder" })) } }
        rule.waitForIdle()
    }
    protected fun lyrics() { rule.onNodeWithContentDescription("Paroles").performClick(); rule.waitForIdle() }
    protected fun shot(name: String) = captureScreenRoboImage("build/ecrans/$name.png")
    protected val phone = "w411dp-h891dp-420dpi"
}

/** Trois groupes d'écrans, pour les dessiner en parallèle. */
class Screens1Test : ScreenBase() {
    @Test fun bibliotheque() { show(phone, state()); shot("01-bibliotheque") }
    @Test fun lecteurCouche() { show("w891dp-h411dp-land-420dpi", state().copy(expanded = true)); shot("04-couche") }
    @Test fun tablette() { show("w1280dp-h800dp-land-240dpi", state()); shot("07-tablette") }
    @Test fun texteSeul() { show(phone, state().copy(expanded = true, lyrics = LyricsState.Ready(LyricsDoc(LyricsKind.PLAIN, LyricsSource.ONLINE, demo.replace(Regex("\\[.*?]"), ""))))); lyrics(); shot("10-texte-seul") }
    @Test fun choix() {
        show(phone, state().copy(expanded = true, choices = Choices("Forrest Frank GOOD DAY", results = listOf(
            Candidate(1, "GOOD DAY", "Forrest Frank", 180_200, demo, demo, false), Candidate(2, "GOOD DAY", "Forrest Frank", 176_000, null, demo, false)))))
        shot("13-choix"); rule.onNodeWithText("même durée", substring = true).performClick(); assertTrue("pick 1" in actions.calls)
    }
    @Test fun `la liste cachee ne reagit pas`() {
        show(phone, state().copy(expanded = true, lyrics = LyricsState.Loading))
        rule.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height * .7f)) }
        assertTrue(actions.calls.toString(), actions.calls.isEmpty())
    }
    @Test fun sansPochette() { val s = state(); show(phone, s.copy(expanded = true, current = s.tracks[8])); shot("16-sans-pochette") }
    @Test fun recherche() { show(phone, state().copy(page = Page.Search, query = "party")); shot("22-recherche"); rule.onNodeWithText("YAHWEH").performClick(); assertEquals("play YAHWEH de 3", actions.calls.last()) }
    @Test fun fileAttente() {
        show(phone, state().copy(expanded = true)); rule.onNodeWithContentDescription("File d'attente").performClick(); rule.waitForIdle(); shot("24-file")
        rule.onNodeWithContentDescription("Retirer LEMONADE de la file").performClick()
        val row = with(rule.density) { 60 * density }
        rule.onNodeWithContentDescription("Déplacer JUNE GLOOM", useUnmergedTree = true).performTouchInput { down(center); repeat(30) { moveBy(androidx.compose.ui.geometry.Offset(0f, row * 2.3f / 30)) }; up() }
        rule.waitForIdle(); assertEquals(listOf("remove 6", "move 4 6"), actions.calls)
    }
}

/** Trois groupes d'écrans, pour les dessiner en parallèle. */
class Screens2Test : ScreenBase() {
    @Test fun bibliothequeNuit() { show("w411dp-h891dp-night-420dpi", state()); shot("02-bibliotheque-nuit") }
    @Test fun petit() { show("w320dp-h568dp-320dpi", state().copy(expanded = true)); shot("05-petit") }
    @Test fun grosTexte() { show(phone, state().copy(expanded = true, lyrics = LyricsState.Ready(LyricsDoc(LyricsKind.SYNCED, LyricsSource.ONLINE, demo, 1250, true))), 1.6f); shot("08-gros-texte-pochette"); lyrics(); shot("08-gros-texte") }
    @Test fun introuvable() { show("w360dp-h740dp-320dpi", state().copy(expanded = true, lyrics = LyricsState.Ready(LyricsDoc(LyricsKind.NOT_FOUND, LyricsSource.ONLINE)))); lyrics(); shot("11-introuvable") }
    @Test fun `gestes du lecteur`() {
        show(phone, state().copy(expanded = true)); lyrics()
        rule.onNodeWithText("Une chanson me revient, tranquille").assertIsSelected()
        position.longValue = 14_500; rule.waitForIdle()
        rule.onNodeWithText("Et tout le reste attend, ici").assertIsSelected()
        rule.onNodeWithText("Alors je chante un peu plus fort").performClick()
        rule.onNodeWithContentDescription("Pause").performClick()
        assertEquals(listOf("seek 18000", "toggle"), actions.calls)
    }
    @Test fun `menu et reglages`() {
        show(phone, state().copy(expanded = true)); lyrics()
        rule.onNodeWithContentDescription("Options du morceau").performClick(); rule.waitForIdle(); shot("14-options")
        rule.onNodeWithText("Paroles et calage").performScrollTo().performClick(); rule.waitForIdle(); shot("30-paroles-et-calage")
        rule.onNodeWithText("Décaler toutes les paroles").performClick(); rule.waitForIdle(); shot("31-decaler")
        // Position 11 s, la ligne notée à 14 s est entendue maintenant : tout avance de 3,2 s.
        rule.onNodeWithText("Et tout le reste attend, ici").performClick(); rule.onNodeWithText("Terminé").performClick(); rule.waitForIdle()
        assertEquals(listOf("shift -3200"), actions.calls); rule.onNodeWithText("Terminé").assertDoesNotExist()
    }
    @Test fun onglets() {
        show(phone, state())
        for ((i, t) in listOf("Playlists", "Albums", "Artistes", "Dossiers").withIndex()) { rule.onNodeWithText(t).performClick(); rule.waitForIdle(); shot("${17 + i}-${t.lowercase()}") }
    }
    @Test fun optionsMorceau() {
        show(phone, state()); rule.onNodeWithContentDescription("Options de LEMONADE").performClick(); rule.waitForIdle(); shot("23-options-morceau")
        rule.onNodeWithText("Ajouter à une playlist").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Route du soir").performClick(); assertTrue("ajouter 1 LEMONADE" in actions.calls)
    }
    @Test fun reglages() { show(phone, state()); rule.onNodeWithContentDescription("Réglages").performClick(); rule.waitForIdle(); shot("25-reglages") }
}

/** Trois groupes d'écrans, pour les dessiner en parallèle. */
class Screens3Test : ScreenBase() {
    @Test fun lecteur() { show(phone, state().copy(expanded = true)); shot("03-lecteur") }
    @Test fun pliant() { show("w673dp-h841dp-320dpi", state().copy(expanded = true)); shot("06-pliant") }
    @Test fun calage() { show(phone, state().copy(expanded = true, timing = Timing(Lrc.parse(demo).map { it.text }.filter { it.isNotEmpty() }, listOf(2000, 6000)))); shot("09-calage") }
    @Test fun autorisation() { show(phone, UiState(permission = false, loading = false)); shot("12-autorisation") }
    @Test fun `la ligne suit la lecture meme loin dans le morceau`() {
        val long = (0 until 80).joinToString("\n") { "[%02d:%02d.00]Ligne numéro %d".format(it * 3 / 60, it * 3 % 60, it) }
        show(phone, state().copy(expanded = true, lyrics = LyricsState.Ready(LyricsDoc(LyricsKind.SYNCED, LyricsSource.ONLINE, long)))); lyrics()
        position.longValue = 60 * 3000L + 100; rule.waitForIdle()
        rule.onNodeWithText("Ligne numéro 60").assertIsDisplayed().assertIsSelected()
    }
    @Test fun paroles() { show(phone, state().copy(expanded = true)); lyrics(); shot("15-paroles") }
    @Test fun album() { show(phone, state().copy(page = Page.Album("album1|forrestfrank"))); shot("21-album") }
    @Test fun nouvellePlaylist() {
        show(phone, state()); rule.onNodeWithText("Playlists").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Nouvelle playlist").performClick(); rule.waitForIdle(); shot("29-nouvelle-playlist")
        rule.onNodeWithText("Enregistrer").assertIsNotEnabled()
        rule.onNode(hasSetTextAction()).performTextInput("Matin"); rule.onNodeWithText("Enregistrer").performClick()
        assertTrue("creer Matin null" in actions.calls)
    }
    @Test fun `tablette cote a cote`() {
        show("w1280dp-h800dp-land-240dpi", state()); rule.onNodeWithText("LEMONADE").performClick(); lyrics(); shot("26-tablette-paroles")
        assertEquals(listOf("play LEMONADE de 11"), actions.calls); rule.onNodeWithContentDescription("Revenir à la liste").assertDoesNotExist()
    }
    @Test fun artiste() { show(phone, state().copy(page = Page.Artist("partywave"))); shot("27-artiste"); rule.onNodeWithText("Forrest Frank (3)").performClick(); assertEquals("open Artist(key=forrestfrank)", actions.calls.last()) }
    @Test fun tri() { show(phone, state()); rule.onNodeWithContentDescription("Trier et filtrer").performClick(); rule.waitForIdle(); shot("28-tri"); rule.onNodeWithText("À plusieurs artistes").performClick(); assertTrue("filter DUETS" in actions.calls) }
    @Test fun miseAJour() {
        val u = Update("9.9.0", news = listOf("Les réglages ont leur propre page", "Les listes défilent mieux"), size = 2_400_000)
        show(phone, state().copy(update = u, offer = true)); shot("32-mise-a-jour"); assertEquals(listOf("propose"), actions.calls)
        rule.onNodeWithText("Installer, 2,4 Mo").performClick(); assertEquals("installer", actions.calls.last())
        ui.value = ui.value.copy(offer = false, update = u.copy(progress = .4f)); rule.waitForIdle(); rule.onNodeWithText("Téléchargement : 40 %").assertExists()
        ui.value = ui.value.copy(update = u); rule.waitForIdle(); rule.onNodeWithText("Plus tard").performClick(); rule.waitForIdle()
        assertEquals("plus tard", actions.calls.last()); rule.onNodeWithText("Plus tard").assertDoesNotExist()
    }
    @Test fun `la mise a jour attend que le lecteur soit range`() {
        show(phone, state().copy(update = Update("9.9.0"), offer = true, expanded = true)); assertTrue(actions.calls.isEmpty())
        ui.value = ui.value.copy(expanded = false); rule.waitForIdle(); rule.onNodeWithText("Installer").assertExists()
    }
    @Test fun apparence() {
        show(phone, state().copy(page = Page.Settings)); shot("33-reglages")
        rule.onNodeWithText("Corail").performScrollTo().performClick(); assertEquals("look SYSTEM CORAL false", actions.calls.last())
        rule.onNodeWithText("Sombre").performClick(); assertEquals("look DARK COVER false", actions.calls.last())
        rule.onNodeWithContentDescription("Grande").performScrollTo().performClick(); assertEquals("taille 2", actions.calls.last())
        rule.onNodeWithText("Chercher une mise à jour").performScrollTo().performClick(); assertEquals("verifier", actions.calls.last())
        ui.value = ui.value.copy(look = Look(Mode.DARK, Palette.CORAL), update = Update("9.9.0")); rule.waitForIdle(); shot("39-reglages-bas")
    }
    @Test fun partager() {
        show(phone, state().copy(page = Page.Settings)); val t = rule.onNodeWithText("Partager avec d'autres lecteurs").performScrollTo()
        t.assertIsOff().performClick(); assertEquals("folder", actions.calls.last())
        ui.value = ui.value.copy(folder = "Music"); rule.waitForIdle(); t.assertIsOn().performClick(); assertEquals("ne partage plus", actions.calls.last())
    }
    @Test fun signaler() {
        show(phone, state().copy(page = Page.Settings)); rule.onNodeWithText("Signaler un problème").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("Ça coupe"); shot("42-signaler"); rule.onNodeWithText("Envoyer").performClick(); assertEquals("signale Ça coupe", actions.calls.last())
    }
    @Test fun couleurs() {
        show(phone, state().copy(look = Look(Mode.DARK, Palette.CORAL), page = null)); shot("34-corail-sombre")
        ui.value = ui.value.copy(look = Look(Mode.LIGHT, Palette.FOREST)); rule.waitForIdle(); shot("35-foret-clair")
        ui.value = ui.value.copy(look = Look(Mode.DARK, Palette.COVER, true), current = tracks()[1]); rule.waitForIdle(); shot("36-pochette-noir")
        ui.value = ui.value.copy(expanded = true, playing = false, look = Look()); rule.waitForIdle(); shot("37-lecteur-pause")
    }
    @Test fun `glisser la pochette et ranger le lecteur`() {
        show(phone, state().copy(expanded = true))
        rule.onNodeWithContentDescription("Pochette").performTouchInput { swipeLeft() }; rule.waitForIdle(); assertEquals(listOf("next"), actions.calls)
        rule.onNodeWithContentDescription("Pochette").performTouchInput { swipeRight() }; rule.waitForIdle(); assertEquals("previous", actions.calls.last())
        rule.onNodeWithContentDescription("Pochette").performTouchInput { swipeDown(startY = top, endY = top + 60f, durationMillis = 600) }; rule.waitForIdle(); assertEquals(2, actions.calls.size)
        rule.onNodeWithContentDescription("Pochette").performTouchInput { swipeDown() }; rule.waitForIdle(); assertEquals("expand false", actions.calls.last())
    }
}

class ListenTest : ScreenBase() {
    private val missing = LyricsState.Ready(LyricsDoc(LyricsKind.NOT_FOUND, LyricsSource.ONLINE))
    @Test fun `un morceau introuvable propose l'ecoute`() {
        show(phone, state().copy(expanded = true, canListen = true, lyrics = missing)); lyrics(); shot("43-introuvable-ecoute")
        rule.onNodeWithText("Écouter le morceau").performClick(); rule.waitForIdle(); shot("44-ecoute")
        rule.onNodeWithText("Léger, 160 Mo").performClick(); rule.onNodeWithText("Télécharger et écouter").performClick()
        assertEquals(listOf("ecoute ALIVE LIGHT"), actions.calls)
        // La feuille reste ouverte et montre chaque étape, jusqu'au résultat.
        val t = tracks()[0]; val size = Model.LIGHT.size
        ui.value = ui.value.copy(listening = Listening(Step.DOWNLOAD, .4f, 0, 1, t, size, 130_000)); rule.waitForIdle()
        rule.onAllNodesWithText("64 sur 160 Mo, encore 2 min environ")[0].assertExists(); shot("48-telechargement")
        ui.value = ui.value.copy(model = Model.LIGHT, listening = Listening(Step.LISTEN, .4f, 0, 1, t)); rule.waitForIdle(); shot("49-etape-ecoute")
        rule.onNodeWithText("Continuer en arrière-plan").performClick(); rule.waitForIdle(); shot("50-lecteur-ecoute")
        rule.onNodeWithText("Voir les étapes").performClick(); rule.waitForIdle()
        ui.value = ui.value.copy(listening = null, outcome = Outcome("2 chansons trouvées", "ALIVE : Un chant, Une voix ; Un autre, Une voix")); rule.waitForIdle(); shot("51-resultat")
        rule.onNodeWithText("Terminé").performClick(); rule.waitForIdle(); rule.onNodeWithText("Terminé").assertDoesNotExist()
    }
    @Test fun `un telechargement coupe se reprend`() {
        show(phone, state().copy(expanded = true, canListen = true, lyrics = missing, received = mapOf(Model.PRECISE to 120_000_000L))); lyrics()
        rule.onNodeWithText("Écouter le morceau").performClick(); rule.waitForIdle(); shot("52-reprise")
        rule.onNodeWithText("Reprendre et écouter").performClick(); rule.waitForIdle()
        ui.value = ui.value.copy(outcome = Outcome("Téléchargement interrompu", "Vérifiez la connexion.", true)); rule.waitForIdle()
        rule.onNodeWithText("Relancer").performClick(); rule.waitForIdle(); rule.onNodeWithText("Reprendre et écouter").assertExists()
    }
    @Test fun `une version d'essai se choisit`() {
        show(phone, state().copy(offer = true, update = Update("9.9.1", news = listOf("Le téléchargement se suit"), size = 13_000_000, trial = true))); rule.waitForIdle(); shot("53-essai")
        rule.onNodeWithText("Garder ma version").performClick(); rule.waitForIdle(); assertTrue("plus tard" in actions.calls)
        ui.value = ui.value.copy(update = null, offer = false, page = Page.Settings); rule.waitForIdle()
        rule.onNodeWithText("Recevoir les versions d'essai").performScrollTo().performClick(); assertEquals("essais true", actions.calls.last())
    }
    @Test fun `l'ecoute se suit partout`() {
        val t = tracks()[0]
        show(phone, state().copy(canListen = true, model = Model.PRECISE, listening = Listening(Step.LISTEN, .4f, 2, 9, t))); shot("45-ecoute-en-cours")
        ui.value = ui.value.copy(page = Page.Settings); rule.waitForIdle(); rule.onNodeWithText("Écouter sans demander").performScrollTo(); rule.waitForIdle(); shot("46-reglages-ecoute")
        rule.onNodeWithText("Arrêter").performClick(); assertEquals("n'ecoute plus", actions.calls.last())
        ui.value = ui.value.copy(listening = null); rule.waitForIdle(); rule.onNodeWithText("3 morceaux pourraient y gagner leurs paroles").performClick(); rule.waitForIdle(); shot("47-tout-ecouter")
        rule.onNodeWithText("Écouter 3 morceaux").performClick(); assertEquals("ecoute null PRECISE", actions.calls.last())
    }
    @Test fun `un telephone 32 bits ne propose rien`() {
        show(phone, state().copy(expanded = true, lyrics = missing)); lyrics(); rule.onNodeWithText("Écouter le morceau").assertDoesNotExist()
    }
}

class TabsTest : ScreenBase() {
    @Test fun `l'onglet ouvert reste visible avec un grand texte`() {
        show("w360dp-h780dp-480dpi", state(), 1.15f); rule.onNodeWithText("Dossiers").performScrollTo().performClick(); rule.waitForIdle(); shot("38-onglets")
        val b = rule.onNodeWithText("Dossiers").assertIsSelected().getBoundsInRoot(); assertTrue("$b", b.right.value <= 360f)
    }
}

class SmallSettingsTest : ScreenBase() {
    @Test fun `reglages sur un S9`() { show("w360dp-h740dp-night-640dpi", state().copy(page = Page.Settings), 1.1f); shot("40-reglages-s9") }
    @Test fun `reglages sur tablette`() { show("w1280dp-h800dp-land-240dpi", state().copy(page = Page.Settings)); shot("41-reglages-tablette") }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MemoTest {
    @Test fun `une parole trouvee ne refait pas les albums`() {
        val a = UiState(tracks = tracks(), statuses = mapOf()); val first = a.albums
        assertSame(first, a.copy(statuses = mapOf("x" to LyricStatus.SYNCED)).albums)
        assertNotSame(first, a.copy(foundAlbums = mapOf("x" to "y")).albums)
    }
    @Test fun nouveautes() = assertEquals(listOf("Plus beau"), Updates.news("## Titre\r\n- Plus beau\r\n* Truc by @x in https://github.com/x"))
}

/** Sur toutes les teintes possibles, le texte garde le contraste demandé par les règles d'accessibilité. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ColorsTest {
    @Test fun lisible() {
        val seeds = Palette.entries.mapNotNull { it.seed } + (0 until 360 step 15).flatMap { h -> listOf(.3f, 1f).map { s -> androidx.compose.ui.graphics.Color.hsv(h.toFloat(), s, .8f) } }
        fun check(name: String, a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color) {
            val r = androidx.core.graphics.ColorUtils.calculateContrast(android.graphics.Color.valueOf(a.red, a.green, a.blue).toArgb(), android.graphics.Color.valueOf(b.red, b.green, b.blue).toArgb())
            assertTrue("$name : $r", r >= 4.5)
        }
        for (seed in seeds) for (dark in listOf(true, false)) for (black in listOf(true, false)) schemeOf(seed, dark, black).run {
            check("titre", onSurface, surface); check("détail", onSurfaceVariant, surface); check("détail sur menu", onSurfaceVariant, surfaceContainerHighest)
            check("accent", primary, surface); check("accent sur menu", primary, surfaceContainerLow); check("bouton", onPrimary, primary); check("tuile", onSecondaryContainer, secondaryContainer)
        }
    }
}
