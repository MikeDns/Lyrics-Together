package com.lyricpilote.app.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import com.lyricpilote.app.core.Titles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MusicLibrary(private val context: Context) {
    /** À la racine d'une carte mémoire, Android donne son numéro comme album. */
    private val cardName = Regex("[0-9A-F]{4}-[0-9A-F]{4}")
    private val notMusic = Regex("/(recordings?|call|voicemail|voice recorder|whatsapp[^/]*|ringtones|notifications|alarms)/", RegexOption.IGNORE_CASE)

    private val storage = Regex("^/storage/(emulated/\\d+|[^/]+)/?")

    suspend fun load(): List<Track> = withContext(Dispatchers.IO) {
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.DATE_ADDED)
        val found = mutableListOf<Track>()
        context.contentResolver.query(
            base, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000", null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val file = c.getString(1) ?: continue
                val path = c.getString(5).orEmpty()
                if (notMusic.containsMatchIn(path)) continue
                val name = Titles.parse(c.getString(2) ?: file.substringBeforeLast('.'), c.getString(3))
                val id = c.getLong(0)
                val folder = path.substringBeforeLast('/', "").replace(storage, "")
                found += Track(id, ContentUris.withAppendedId(base, id), file, name.title, name.artist, c.getLong(4),
                    c.getString(6).orEmpty().takeUnless { it == "<unknown>" || cardName.matches(it) || it == folder.substringAfterLast('/') }.orEmpty(), c.getLong(7), c.getInt(8),
                    folder, c.getLong(9))
            }
        }
        val order = java.text.Collator.getInstance()
        found.sortedWith { a, b -> order.compare(a.title, b.title) }
    }

    /** Carré, prêt pour les listes et les grilles. */
    suspend fun thumbnail(track: Track): Bitmap? = artwork(track, 300)?.let { b ->
        withContext(Dispatchers.Default) {
            val side = minOf(b.width, b.height)
            val square = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
            (if (side > 360) Bitmap.createScaledBitmap(square, 360, 360, true) else square).let { it.copy(Bitmap.Config.RGB_565, false) ?: it }
        }
    }

    suspend fun artwork(track: Track, sizePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val reader = MediaMetadataRetriever()
        try {
            reader.setDataSource(context, track.uri)
            val bytes = reader.embeddedPicture ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= sizePx) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Exception) {
            null
        } finally {
            runCatching { reader.release() }
        }
    }
}
