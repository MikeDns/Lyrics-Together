package com.lyricpilote.app.data

import android.content.Context
import android.os.Build
import com.lyricpilote.app.BuildConfig
import java.io.File

/** Garde sur le téléphone la trace du dernier plantage. Rien ne part sans que l'utilisateur l'envoie. */
class Reports(context: Context) {
    private val file = File(context.filesDir, "plantage.txt")

    fun watch() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { file.writeText("Version ${BuildConfig.VERSION_NAME}\n" + e.stackTraceToString().take(6000)) }
            before?.uncaughtException(thread, e)
        }
    }

    fun lastCrash(): String? = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()
    fun clear() { file.delete() }

    /** Ni compte, ni liste de morceaux : la version, le modèle et la trace. */
    fun compose(words: String): String = listOfNotNull("Lyrics Together : problème signalé", words.trim(),
        "Version ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}",
        lastCrash()?.let { "Dernier plantage\n$it" }).joinToString("\n\n")
}
