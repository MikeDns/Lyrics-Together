package com.lyricpilote.app

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import androidx.media3.session.MediaSession
import java.util.concurrent.TimeUnit
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ApplicationProvider
import com.lyricpilote.app.playback.PlaybackService
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Une classe par version : Robolectric ne charge qu'un Android par processus. */
@Config(sdk = [23]) class StartAndroid6Test : StartTest()
@Config(sdk = [27]) class StartAndroid8Test : StartTest()
@Config(sdk = [29]) class StartAndroid10Test : StartTest()
@Config(sdk = [35]) class StartAndroid15Test : StartTest()

@RunWith(RobolectricTestRunner::class)
abstract class StartTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test fun `demarre, se connecte au lecteur et lance un morceau`() {
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlaybackService::class.java),
            service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)))
        val a = Robolectric.buildActivity(MainActivity::class.java).setup()
        val vm = ViewModelProvider(a.get())[AppViewModel::class.java]
        fun wait() = repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS); Thread.sleep(5) }
        wait()
        assertNull(vm.ui.value.message)
        val uri = android.net.Uri.parse("content://media/external/audio/media/5")
        vm.play(com.lyricpilote.app.data.Track(5, uri, "a.m4a", "A", "B", 60_000), emptyList()); wait()
        val player = service.get().onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            app.packageName, 1, 1, 1, 1, true, android.os.Bundle.EMPTY))!!.player
        assertEquals("L'adresse du fichier doit arriver au lecteur", uri, player.currentMediaItem?.localConfiguration?.uri)
        // Le réglage de l'appli et le bouton de l'écran de verrouillage disent la même chose.
        val buttons = { service.get().onGetSession(MediaSession.ControllerInfo.createTestOnlyControllerInfo(app.packageName, 1, 1, 1, 1, true, android.os.Bundle.EMPTY))!!.mediaButtonPreferences }
        assertEquals("Afficher l'artiste", buttons().single().displayName)
        vm.setLockLine(false); wait()
        assertEquals("Afficher les paroles", buttons().single().displayName); assertFalse(vm.ui.value.lockLine)
        assertEquals("B", player.currentMediaItem?.mediaMetadata?.albumArtist)
        a.pause().stop().destroy(); service.destroy()
    }

    @Test fun `le lecteur demarre et s'arrete`() {
        val s = Robolectric.buildService(PlaybackService::class.java).create()
        assertNotNull(s.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)))
        s.destroy()
    }
}
