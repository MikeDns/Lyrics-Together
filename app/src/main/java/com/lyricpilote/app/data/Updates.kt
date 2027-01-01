package com.lyricpilote.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.lyricpilote.app.BuildConfig
import com.lyricpilote.app.core.Rules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val version: String, val url: String, val sha256: String, val size: Long, val news: List<String> = emptyList(), val trial: Boolean = false)

/**
 * Deux niveaux : les règles (des listes de mots) se mettent à jour en silence, l'appli après un appui.
 * Android refuse de toute façon une version qui n'est pas signée avec la même clé.
 */
class Updates(
    private val context: Context,
    private val api: String = "https://api.github.com/repos/MikeDns/Lyrics-Together/releases/latest",
    private val rulesUrl: String = "https://raw.githubusercontent.com/MikeDns/Lyrics-Together/main/regles.json",
    private val all: String = "https://api.github.com/repos/MikeDns/Lyrics-Together/releases?per_page=20",
) {
    private val rulesFile = File(context.filesDir, "regles.json")

    fun loadRules() { runCatching { parseRules(rulesFile.readText()) }.getOrNull()?.let { if (it.version > Rules.current.version) Rules.current = it } }

    /** Vrai si de nouvelles règles viennent d'être adoptées. */
    suspend fun refreshRules(): Boolean = withContext(Dispatchers.IO) {
        val text = text(rulesUrl) ?: return@withContext false
        val rules = parseRules(text) ?: return@withContext false
        if (rules.version <= Rules.current.version) return@withContext false
        rulesFile.writeText(text)
        Rules.current = rules
        true
    }

    /** La dernière version stable, ou la dernière tout court avec [trials], si elle est plus récente que celle-ci. */
    suspend fun latest(trials: Boolean = false): Release? = withContext(Dispatchers.IO) {
        try {
            if (!trials) return@withContext release(JSONObject(text(api) ?: return@withContext null))
            val list = JSONArray(text(all) ?: return@withContext null)
            (0 until list.length()).map(list::getJSONObject).filter { !it.optBoolean("draft") }.mapNotNull(::release)
                // À numéro égal, la stable passe devant l'essai dont elle vient.
                .reduceOrNull { a, b -> if (isNewer(b.version, a.version) || b.version == a.version && a.trial) b else a }
        } catch (e: JSONException) { throw IOException("Réponse illisible", e) }
    }

    private fun release(j: JSONObject): Release? {
        val version = j.getString("tag_name").removePrefix("v").removeSuffix("-essai")
        if (!isNewer(version, BuildConfig.VERSION_NAME)) return null
        val assets = j.getJSONArray("assets")
        return (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") }?.let {
            val digest = it.optString("digest").removePrefix("sha256:")
            if (digest.length != 64) null else Release(version, it.getString("browser_download_url"), digest, it.getLong("size"), news(j.optString("body")), j.optBoolean("prerelease"))
        }
    }

    suspend fun download(r: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val out = File(context.cacheDir, "maj.apk")
        val sum = MessageDigest.getInstance("SHA-256")
        val c = open(r.url)
        try {
            if (c.responseCode != 200) throw IOException("Réponse ${c.responseCode}")
            var done = 0L
            c.inputStream.use { input -> out.outputStream().use { o ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    done += n
                    if (done > r.size) throw IOException("Fichier trop long")
                    o.write(buffer, 0, n); sum.update(buffer, 0, n)
                    progress(done.toFloat() / r.size.coerceAtLeast(1))
                }
            } }
        } finally { c.disconnect() }
        if (sum.digest().joinToString("") { "%02x".format(it) } != r.sha256) { out.delete(); throw IOException("Fichier abîmé") }
        out
    }

    /** Confie le fichier à Android, qui vérifie la signature et demande l'accord s'il le faut. */
    suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            s.openWrite("appli", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            s.commit(PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags).intentSender)
        }
    }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 25_000
        setRequestProperty("User-Agent", "LyricsTogether/${BuildConfig.VERSION_NAME}")
    }

    /** Null si la page n'existe pas : aucune version publiée pour l'instant. */
    private fun text(url: String): String? {
        val c = open(url)
        try {
            return when (c.responseCode) {
                200 -> c.inputStream.bufferedReader().use { it.readText() }
                404 -> null
                else -> throw IOException("Réponse ${c.responseCode}")
            }
        } finally { c.disconnect() }
    }

    companion object {
        /** Réponse d'Android à l'installation : message à montrer, ou null si tout va bien. */
        val results = MutableSharedFlow<String>(extraBufferCapacity = 1)

        /** Les nouveautés écrites pour l'utilisateur ; les lignes produites par GitHub portent des liens. */
        fun news(body: String) = body.lines().map(String::trim).filter { (it.startsWith("- ") || it.startsWith("* ")) && "http" !in it }.map { it.drop(2).trim() }.take(6)

        fun isNewer(a: String, b: String): Boolean {
            fun parts(v: String): List<Int>? = v.split('.').map { it.toIntOrNull() ?: return null }
            val x = parts(a) ?: return false
            val y = parts(b) ?: return false
            for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
            return false
        }

        fun parseRules(text: String): Rules? = try {
            val j = JSONObject(text)
            fun list(k: String): List<String> { val a: JSONArray = j.getJSONArray(k); return (0 until a.length()).map(a::getString) }
            Rules.checked(j.getInt("version"), list("bruit"), list("chaines"), list("compilations"))
        } catch (_: JSONException) { null }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updates.results.tryEmit("Mise à jour annulée.")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> Updates.results.tryEmit("Cette version ne peut pas remplacer celle du téléphone.")
            PackageInstaller.STATUS_FAILURE_STORAGE -> Updates.results.tryEmit("Pas assez de place pour la mise à jour.")
            else -> Updates.results.tryEmit("Android a refusé la mise à jour.")
        }
    }
}
