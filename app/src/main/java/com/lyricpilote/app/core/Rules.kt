package com.lyricpilote.app.core

/**
 * Ce qui change plus vite que l'appli : mots parasites des titres, chaînes, compilations de fans.
 * Ces listes se mettent à jour toutes seules depuis le dépôt (regles.json), sans réinstaller.
 * Ce sont des mots, jamais du code ni des expressions régulières.
 */
data class Rules(
    val version: Int = 1,
    val noise: List<String> = listOf("official", "officiel", "lyric", "lyrics", "paroles", "audio", "video", "vidéo", "clip", "visualizer", "visualiser", "hd", "hq", "4k"),
    val channels: List<String> = listOf("lyric", "lyrics", "paroles", "records", "channel", "playlist", "playlists", "nation", "tv"),
    val compilations: List<String> = listOf("video", "videos", "songs", "hits", "playlist", "mix", "greatest", "best of", "top", "now that", "platinum",
        "various", "unknown", "youtube", "music", "lyric", "lyrics", "worship", "christian", "null"),
) {
    private fun any(words: List<String>) = words.joinToString("|") { Regex.escape(it) }
    val noisyBrackets by lazy { Regex("[(\\[][^()\\[\\]]*\\b(?:${any(noise)})\\b[^()\\[\\]]*[)\\]]", RegexOption.IGNORE_CASE) }
    val channel by lazy { Regex("(?i:\\b(?:${any(channels)})\\b)|\\w(?:Only|Lyrics|Music|TV)$") }
    val fanMade by lazy { Regex("\\b(?:${any(compilations)})\\b", RegexOption.IGNORE_CASE) }

    companion object {
        @Volatile var current = Rules()

        /** Un fichier abîmé ou démesuré est ignoré : les règles en place restent. */
        fun checked(version: Int, noise: List<String>, channels: List<String>, compilations: List<String>): Rules? {
            fun ok(l: List<String>) = l.size in 1..300 && l.all { it.isNotBlank() && it.length <= 40 }
            return if (version > 0 && ok(noise) && ok(channels) && ok(compilations)) Rules(version, noise, channels, compilations) else null
        }
    }
}
