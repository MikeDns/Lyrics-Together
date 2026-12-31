package com.lyricpilote.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Playlist(val id: Long, val name: String, val keys: List<String>)

/** Albums cités par le service de paroles, par morceau. Une liste vide veut dire « déjà cherché ». */
class AlbumStore(context: Context) {
    private val file = File(context.filesDir, "albums.json")
    fun read(): Map<String, List<String>> = runCatching {
        val j = JSONObject(file.readText())
        j.keys().asSequence().associateWith { k -> j.getJSONArray(k).let { a -> (0 until a.length()).map(a::getString) } }
    }.getOrDefault(emptyMap())
    @Synchronized fun write(m: Map<String, List<String>>) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(JSONObject().apply { m.forEach { (k, v) -> put(k, JSONArray(v)) } }.toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }
}

/** Favoris, playlists et nombre d'écoutes, repérés par [Track.key]. */
data class Lists(
    val favorites: List<String> = emptyList(), val playlists: List<Playlist> = emptyList(), val plays: Map<String, Int> = emptyMap(),
)

class ListsStore(context: Context) {
    private val file = File(context.filesDir, "listes.json")

    fun read(): Lists = runCatching {
        val j = JSONObject(file.readText())
        val p = j.getJSONArray("playlists")
        val n = j.getJSONObject("ecoutes")
        Lists(j.getJSONArray("favoris").strings(),
            (0 until p.length()).map { p.getJSONObject(it) }.map { Playlist(it.getLong("id"), it.getString("nom"), it.getJSONArray("morceaux").strings()) },
            n.keys().asSequence().associateWith { n.getInt(it) })
    }.getOrDefault(Lists())

    @Synchronized fun write(l: Lists) {
        val json = JSONObject().put("favoris", JSONArray(l.favorites)).put("ecoutes", JSONObject(l.plays))
            .put("playlists", JSONArray(l.playlists.map { JSONObject().put("id", it.id).put("nom", it.name).put("morceaux", JSONArray(it.keys)) }))
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private fun JSONArray.strings() = (0 until length()).map(::getString)
}
