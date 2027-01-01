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
import android.os.SystemClock
import android.util.Log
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

/** Écoute les morceaux un par un, même écran éteint. Le son ne quitte pas le téléphone. */
class ListenService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var lock: PowerManager.WakeLock? = null
    private var shown = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foreground()) { end(Outcome("Écoute impossible", "Android a refusé de la lancer. Gardez l'appli ouverte, puis relancez.", true)); finish(); return START_NOT_STICKY }
        if (intent?.action == STOP) { outcome.value = STOPPED; finish() }
        else if (job?.isActive != true) job = scope.launch {
            try { work() }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { Log.w("Ecoute", e); end(Outcome("Écoute interrompue", "Une erreur inattendue l'a arrêtée (${e.javaClass.simpleName}). Relancez, et signalez-la si elle revient.", true)) }
            // Une tâche annulée a déjà fait son ménage : le refaire viderait la file d'une écoute relancée entre-temps.
            withContext(Dispatchers.Main) { finish() }
        }
        return START_NOT_STICKY
    }

    /**
     * Sans passer par ServiceCompat : il efface le type « traitement média », et Android refuse alors le service.
     * Chaque type a son propre quota d'heures : si l'un est refusé, l'autre peut encore passer.
     */
    private fun foreground(): Boolean {
        val n = notification(state.value)
        if (Build.VERSION.SDK_INT < 29) { startForeground(ID, n); return true }
        val types = if (Build.VERSION.SDK_INT >= 35) listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        return types.any { t -> try { startForeground(ID, n, t); true } catch (e: IllegalStateException) { Log.w("Ecoute", e); false } catch (e: SecurityException) { Log.w("Ecoute", e); false } }
    }

    /** Android limite ces travaux à quelques heures par jour. */
    override fun onTimeout(startId: Int, fgsType: Int) { end(Outcome("Écoute en pause", "Android limite ce travail à quelques heures par jour. Relancez plus tard.", true)); finish() }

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
            fun got(p: Float, left: Long?) = tell(Listening(Step.DOWNLOAD, p, 0, synchronized(queue) { queue.size }, synchronized(queue) { queue.firstOrNull() }, m.size, left))
            got(0f, null)
            val pace = Pace()
            try { models.download(m) { p -> got(p, pace.left(p)) } }
            catch (_: Models.NoRoom) { end(Outcome("Pas assez de place", "Il faut environ ${m.size / 1_000_000} Mo libres pour télécharger le modèle.", true)); return }
            catch (_: IOException) { end(Outcome("Téléchargement interrompu", "Vérifiez la connexion, puis relancez : il reprendra où il en était.", true)); return }
        }
        val lyrics = LyricsRepository(LyricsStore(this), LyricsFolder(this), LrcLib())
        var done = 0
        var found = 0
        var failed = 0
        var only: Outcome? = null
        try {
            Engine(models.dir(model)).use { engine ->
                while (true) {
                    val t = synchronized(queue) { queue.firstOrNull() } ?: break
                    if (weak()) { end(Outcome("Écoute arrêtée", "La batterie est faible. Branchez le téléphone, puis relancez.", true)); return }
                    val pace = Pace()
                    fun step(p: Float, step: Step = Step.LISTEN) = tell(Listening(step, p, done, done + synchronized(queue) { queue.size }, t, leftMs = pace.left(p)))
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
                        step(1f, Step.SEARCH)
                        val doc = lyrics.fromHearing(t, heard, before)
                        // Un réglage fait à la main pendant l'écoute l'emporte.
                        if (lyrics.local(t) == before) {
                            lyrics.save(t, doc); results.emit(t to doc); PlaybackService.lyricsChanged()
                            if (doc.kind == LyricsKind.SYNCED) found++
                            only = Outcome.of(t, doc)
                        }
                    } catch (_: IOException) { failed++ } catch (_: SecurityException) { failed++ }
                    done++
                    synchronized(queue) { if (queue.firstOrNull() == t) queue.removeFirst() }
                }
            }
        } catch (_: IOException) { models.delete(); end(Outcome("Modèle abîmé", "Relancez pour le télécharger à nouveau.", true)); return }
        if (done > 0) end(only.takeIf { done == 1 } ?: Outcome.of(done, found, failed))
    }

    private fun weak(): Boolean {
        val b = getSystemService(BATTERY_SERVICE) as BatteryManager
        return b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 1..14 && (Build.VERSION.SDK_INT < 23 || !b.isCharging)
    }

    private fun tell(l: Listening) {
        val old = state.value
        // Le téléchargement avance par petits morceaux : inutile de redessiner pour chacun.
        if (old != null && old.step == l.step && old.track == l.track && l.progress < 1f && l.progress - old.progress in 0f..0.002f && l.progress > 0f && old.progress > 0f) return
        state.value = l
        // Android ignore les notifications trop fréquentes.
        val now = System.currentTimeMillis()
        if (now - shown < 1000 && l.progress > 0f && old?.step == l.step) return
        shown = now
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification(l))
    }

    /** Dit comment ça s'est fini : dans l'appli si elle est ouverte, sinon par une notification. */
    private fun end(o: Outcome) {
        outcome.value = o
        val me = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
        if (me.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL_END, "Fin de l'écoute", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(END, NotificationCompat.Builder(this, CHANNEL_END).setSmallIcon(R.drawable.ic_notification).setContentIntent(open).setAutoCancel(true)
            .setContentTitle(o.title).setContentText(o.detail).setStyle(NotificationCompat.BigTextStyle().bigText(o.detail)).build())
    }

    /** Estime le temps restant d'après la vitesse depuis le départ. Se tait tant que l'estimation ne vaut rien. */
    private class Pace {
        private var from = -1f
        private val at = SystemClock.elapsedRealtime()
        fun left(p: Float): Long? {
            if (from < 0f) from = p
            val spent = SystemClock.elapsedRealtime() - at
            return if (spent < 4000 || p - from < .02f || p >= 1f) null else (spent * (1 - p) / (p - from)).toLong()
        }
    }

    private fun notification(l: Listening?): Notification {
        if (Build.VERSION.SDK_INT >= 26) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Écoute des morceaux", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ListenService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification).setContentIntent(open).setOngoing(true).setSilent(true)
            .setContentTitle(l?.title ?: "Écoute des morceaux").setContentText(l?.detail)
            .setProgress(100, ((l?.progress ?: 0f) * 100).toInt(), l?.measured != true).addAction(0, "Arrêter", stop).build()
    }

    companion object {
        private const val ID = 7
        private const val END = 8
        private const val CHANNEL_END = "ecoute-fin"
        private val STOPPED = Outcome("Écoute arrêtée", "Ce qui est déjà téléchargé ou trouvé est gardé.", true)
        private const val CHANNEL = "ecoute"
        private const val STOP = "arreter"
        private val queue = ArrayDeque<Track>()
        @Volatile private var wanted = Model.PRECISE

        val state = MutableStateFlow<Listening?>(null)
        val results = MutableSharedFlow<Pair<Track, LyricsDoc>>()
        val outcome = MutableStateFlow<Outcome?>(null)

        /** Sous 3,3 Go de mémoire, Android fermerait l'appli avec le modèle précis. */
        fun suited(context: Context): Model {
            val m = ActivityManager.MemoryInfo().also { (context.getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
            return if (m.totalMem < 3_300_000_000) Model.LIGHT else Model.PRECISE
        }

        /** Faux si Android refuse de démarrer, parce que l'appli n'est plus à l'écran. */
        fun start(context: Context, tracks: List<Track>, model: Model): Boolean {
            wanted = model; outcome.value = null
            (context.getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(END)
            synchronized(queue) { val known = queue.map { it.key }.toSet(); queue += tracks.filter { it.key !in known } }
            return try { ContextCompat.startForegroundService(context, Intent(context, ListenService::class.java)); true }
            catch (_: IllegalStateException) { synchronized(queue) { queue.clear() }; false }
        }

        fun stop(context: Context) { if (state.value != null) outcome.value = STOPPED; synchronized(queue) { queue.clear() }; context.stopService(Intent(context, ListenService::class.java)) }
    }
}
