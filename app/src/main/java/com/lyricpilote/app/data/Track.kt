package com.lyricpilote.app.data

import android.net.Uri
import com.lyricpilote.app.core.Titles

data class Track(
    val id: Long, val uri: Uri, val fileName: String,
    val title: String, val artist: String, val durationMs: Long,
    val album: String = "", val albumId: Long = 0, val number: Int = 0, val folder: String = "", val addedAt: Long = 0,
) {
    /** Nom du fichier sans extension : c'est lui qui relie un morceau à son .lrc. */
    val baseName: String get() = fileName.substringBeforeLast('.')
    /** Survit à une réindexation du téléphone, contrairement à [id]. */
    val key: String get() = "$fileName|${durationMs / 1000}"
    /** « Forrest Frank, PARTY WAVE » se range chez Forrest Frank. */
    val mainArtist: String by lazy { Titles.mainArtist(artist) }
}
