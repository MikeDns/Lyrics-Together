package com.lyricpilote.app.playback

import android.app.PendingIntent
import androidx.annotation.OptIn
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.lyricpilote.app.MainActivity
import com.lyricpilote.app.core.Lrc
import com.lyricpilote.app.data.LyricsDoc
import com.lyricpilote.app.data.LyricsStore
import com.lyricpilote.app.ui.Sleep
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var ticker: Job? = null
    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private val onPrefs = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == ON) session?.setMediaButtonPreferences(listOf(lineButton()))
    }

    /** Dans les commandes de l'écran de verrouillage : passe de l'artiste à la ligne chantée, et retour. */
    private fun lineButton(): CommandButton {
        val on = prefs.getBoolean(ON, true)
        return CommandButton.Builder(if (on) CommandButton.ICON_SUBTITLES else CommandButton.ICON_SUBTITLES_OFF)
            .setDisplayName(if (on) "Afficher l'artiste" else "Afficher les paroles").setSessionCommand(SWITCH_LINE).build()
    }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) cancelSleep()
            }
        })
        exo = player
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(Commands())
            .setMediaButtonPreferences(listOf(lineButton())).build()
        prefs.registerOnSharedPreferenceChangeListener(onPrefs)
        ticker = scope.launch { showSungLine(player) }
    }

    /**
     * Met la ligne chantée à la place de l'artiste, donc sur l'écran de verrouillage, la montre ou la voiture.
     * Le service lit lui-même les paroles enregistrées : cela continue quand l'appli est fermée.
     */
    private suspend fun showSungLine(player: ExoPlayer) {
        val store = LyricsStore(this)
        var known: Pair<String, Int>? = null
        var doc: LyricsDoc? = null
        var shown = -1
        while (true) {
            val item = player.currentMediaItem
            val key = item?.mediaMetadata?.extras?.getString(KEY)
            if (key != null) {
                val wanted = key to version
                if (wanted != known) {
                    doc = withContext(Dispatchers.IO) { store.read(key) }
                    known = wanted
                    // Le morceau quitté reprend son artiste, pour ne pas garder une vieille ligne.
                    if (shown in 0 until player.mediaItemCount && shown != player.currentMediaItemIndex) setLine(player, shown, null)
                }
                val d = doc
                val line = if (d == null || !player.isPlaying || !prefs.getBoolean(ON, true)) null
                    else d.lines.getOrNull(Lrc.activeIndex(d.lines, player.currentPosition, d.offsetMs))?.text?.ifBlank { null }
                if (player.currentMediaItem?.mediaId == item.mediaId) { shown = player.currentMediaItemIndex; setLine(player, shown, line) }
            }
            delay(200)
        }
    }

    private fun setLine(player: ExoPlayer, index: Int, line: String?) {
        val item = player.getMediaItemAt(index)
        val meta = item.mediaMetadata
        val text = line ?: meta.albumArtist ?: return
        // Même fichier, seules les étiquettes changent : le lecteur ne coupe pas le son.
        if (meta.artist != text) player.replaceMediaItem(index, item.buildUpon().setMediaMetadata(meta.buildUpon().setArtist(text).build()).build())
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(onPrefs)
        ticker?.cancel()
        cancelSleep()
        exo = null
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    /**
     * La minuterie vit avec le lecteur, pas avec l'écran : elle tient quand l'appli est fermée.
     * Tout se passe dans le même processus, sur le fil principal.
     */
    companion object {
        const val PREFS = "reglages"
        const val KEY = "cle"
        const val ON = "verrouillage"
        val SWITCH_LINE = SessionCommand("com.lyricpilote.LIGNE", Bundle.EMPTY)
        private var version = 0

        /** Paroles ou calage modifiés : à relire. */
        fun lyricsChanged() { version++ }

        private var exo: ExoPlayer? = null
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private var job: Job? = null
        private val _sleep = MutableStateFlow<Sleep?>(null)
        val sleep = _sleep.asStateFlow()
        val audioSession: Int get() = exo?.audioSessionId ?: 0

        fun sleepIn(ms: Long) {
            cancelSleep()
            _sleep.value = Sleep(SystemClock.elapsedRealtime() + ms)
            job = scope.launch { delay(ms); exo?.pause(); _sleep.value = null }
        }

        fun sleepAtEnd() {
            cancelSleep()
            exo?.pauseAtEndOfMediaItems = true
            _sleep.value = Sleep(null)
        }

        fun cancelSleep() {
            job?.cancel()
            exo?.pauseAtEndOfMediaItems = false
            _sleep.value = null
        }
    }

    /** L'adresse du fichier ne traverse pas la connexion à la session ; elle voyage dans requestMetadata. */
    private inner class Commands : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(SWITCH_LINE).build()).build()

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != SWITCH_LINE.customAction) return super.onCustomCommand(session, controller, customCommand, args)
            prefs.edit { putBoolean(ON, !prefs.getBoolean(ON, true)) }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(
            mediaItems.mapNotNull { item ->
                item.requestMetadata.mediaUri?.takeIf { it.scheme == "content" && it.authority == "media" }
                    ?.let { item.buildUpon().setUri(it).build() }
            })
    }
}
