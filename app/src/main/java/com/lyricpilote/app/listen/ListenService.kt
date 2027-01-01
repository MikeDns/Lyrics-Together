package com.lyricpilote.app.listen

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lyricpilote.app.MainActivity
import com.lyricpilote.app.R
import com.lyricpilote.app.core.Heard
import com.lyricpilote.app.data.*
import com.lyricpilote.app.playback.PlaybackService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

enum class Step { DOWNLOAD, LISTEN }
/** [progress] : du modèle pendant le téléchargement, du morceau pendant l'écoute. */
data class Listening(val step: Step, val progress: Float, val done: Int, val total: Int, val track: Track? = null)

/** Écoute les morceaux un par un, même écran éteint. Le son ne quitte pas le téléphone. */
class ListenService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var lock: PowerManager.WakeLock? = null
    private var shown = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = when { Build.VERSION.SDK_INT >= 35 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING; Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC; else -> 0 }
        try { ServiceCompat.startForeground(this, ID, notification(state.value), type) }
        catch (_: IllegalStateException) { finish(); return START_NOT_STICKY } // Android refuse si l'appli vient de passer à l'arrière-plan.
        if (intent?.action == STOP) finish()
        else if (job?.isActive != true) job = scope.launch {
            work()
            // Une tâche annulée a déjà fait son ménage : le refaire viderait la file d'une écoute relancée entre-temps.
            withContext(Dispatchers.Main) { finish() }
        }
        return START_NOT_STICKY
    }

    /** Android limite ces travaux à quelques heures par jour. */
    override fun onTimeout(startId: Int, fgsType: Int) { messages.tryEmit("Android a mis l'écoute en pause. Relancez-la plus tard."); finish() }

    override fun onDestroy() { scope.cancel(); lock?.takeIf { it.isHeld }?.release(); state.value = null }

    private fun finish() {
        synchronized(queue) { queue.clear() }
        job?.cancel(); state.value = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf()
    }

    private suspend fun work() {
        lock = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LyricsTogether:ecoute").apply { acquire(6 * 3_600_000L) }
        val models = Models(this)
        val model = models.installed() ?: wanted.also { m ->
            try { models.download(m) { p -> tell(Listening(Step.DOWNLOAD, p, 0, synchronized(queue) { queue.size })) } }
            catch (_: Models.NoRoom) { messages.tryEmit("Il faut environ ${m.size / 1_000_000} Mo libres pour écouter les morceaux."); return }
            catch (_: IOException) { messages.tryEmit("Le téléchargement s'est interrompu. Relancez : il reprendra où il en était."); return }
        }
        val lyrics = LyricsRepository(LyricsStore(this), LyricsFolder(this), LrcLib())
        var done = 0
        var found = 0
        var failed = 0
        try {
            Engine(models.dir(model)).use { engine ->
                while (true) {
                    val t = synchronized(queue) { queue.firstOrNull() } ?: break
                    if (weak()) { messages.tryEmit("Écoute arrêtée : la batterie est faible."); return }
                    fun step(p: Float) = tell(Listening(Step.LISTEN, p, done, done + synchronized(queue) { queue.size }, t))
                    step(0f)
                    try {
                        val before = lyrics.local(t)
                        val context = currentCoroutineContext()
                        val heard = ArrayList<Heard>()
                        Sound.slices(this, t.uri, { !context.isActive }) { samples, count, rate, at ->
                            context.ensureActive()
                            heard += engine.listen(samples, count, rate, at)
                            context.ensureActive()
                            step((at + count * 1000L / rate).toFloat() / t.durationMs.coerceAtLeast(1))
                        }
                        context.ensureActive()
                        val doc = lyrics.fromHearing(t, heard, before)
                        // Un réglage fait à la main pendant l'écoute l'emporte.
                        if (lyrics.local(t) == before) {
                            lyrics.save(t, doc); results.emit(t to doc); PlaybackService.lyricsChanged()
                            if (doc.kind == LyricsKind.SYNCED) found++
                        }
                    } catch (_: IOException) { failed++ } catch (_: SecurityException) { failed++ }
                    done++
                    synchronized(queue) { if (queue.firstOrNull() == t) queue.removeFirst() }
                }
            }
        } catch (_: IOException) { models.delete(); messages.tryEmit("Le modèle est abîmé. Relancez pour le télécharger à nouveau."); return }
        if (done > 0) messages.tryEmit(when {
            failed == done -> "Ces fichiers n'ont pas pu être écoutés."
            found == 0 -> "Écoute terminée : pas de paroles reconnues."
            found == 1 -> "Écoute terminée : 1 morceau a maintenant ses paroles."
            else -> "Écoute terminée : $found morceaux ont maintenant leurs paroles."
        })
    }

    private fun weak(): Boolean {
        val b = getSystemService(BATTERY_SERVICE) as BatteryManager
        return b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..14 && (Build.VERSION.SDK_INT < 23 || !b.isCharging)
    }

    private fun tell(l: Listening) {
        state.value = l
        // Android ignore les notifications trop fréquentes.
        val now = System.currentTimeMillis()
        if (now - shown < 1000 && l.progress > 0f) return
        shown = now
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification(l))
    }

    private fun notification(l: Listening?): Notification {
        if (Build.VERSION.SDK_INT >= 26) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Écoute des morceaux", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ListenService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentIntent(open).setOngoing(true).setSilent(true)
            .setContentTitle(if (l?.step == Step.DOWNLOAD) "Téléchargement du modèle" else "Écoute des morceaux")
            .setContentText(l?.track?.let { "${it.title}, ${l.done + 1} sur ${l.total}" })
            .setProgress(100, ((l?.progress ?: 0f) * 100).toInt(), l == null).addAction(0, "Arrêter", stop).build()
    }

    companion object {
        private const val ID = 7
        private const val CHANNEL = "ecoute"
        private const val STOP = "arreter"
        private val queue = ArrayDeque<Track>()
        @Volatile private var wanted = Model.PRECISE

        val state = MutableStateFlow<Listening?>(null)
        val results = MutableSharedFlow<Pair<Track, LyricsDoc>>()
        val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)

        /** Sous 3,3 Go de mémoire, Android fermerait l'appli avec le modèle précis. */
        fun suited(context: Context): Model {
            val m = ActivityManager.MemoryInfo().also { (context.getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
            return if (m.totalMem < 3_300_000_000) Model.LIGHT else Model.PRECISE
        }

        /** Faux si Android refuse de démarrer, parce que l'appli n'est plus à l'écran. */
        fun start(context: Context, tracks: List<Track>, model: Model): Boolean {
            wanted = model
            synchronized(queue) { val known = queue.map { it.key }.toSet(); queue += tracks.filter { it.key !in known } }
            return try { ContextCompat.startForegroundService(context, Intent(context, ListenService::class.java)); true }
            catch (_: IllegalStateException) { synchronized(queue) { queue.clear() }; false }
        }

        fun stop(context: Context) { synchronized(queue) { queue.clear() }; context.stopService(Intent(context, ListenService::class.java)) }
    }
}
