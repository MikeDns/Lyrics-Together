package com.lyricpilote.app.core

import java.text.Normalizer

/** Titre et artiste lisibles, déduits des étiquettes souvent bruitées d'un téléchargement YouTube. */
data class SongName(val title: String, val artist: String)

object Titles {
    private val noisyBrackets get() = Rules.current.noisyBrackets
    private val youtubeId = Regex("\\s*\\[[\\w-]{11}]\\s*$")
    private val featuring = Regex("[(\\[]?\\s*\\b(?:feat\\.?|ft\\.?|w/)\\s[^()\\[\\]]*[)\\]]?", RegexOption.IGNORE_CASE)
    private val quoted = Regex("[\"“”＂].*?[\"“”＂]")
    private val looseApostrophe = Regex("(['’])\\s+(?=s\\b)", RegexOption.IGNORE_CASE)
    private val dash = Regex("\\s+[-–—]\\s+")

    private val bar = Regex("\\s*[|｜]\\s*")
    private val channelTail = Regex("\\s*-\\s*Topic$|\\s*VEVO$", RegexOption.IGNORE_CASE)
    /** Chaînes de paroles et labels : ils publient les morceaux, ils ne les chantent pas. */
    private val channel get() = Rules.current.channel

    /** [title] et [artist] viennent des étiquettes du fichier. Le « Artiste - Titre » du titre l'emporte. */
    fun parse(title: String, artist: String?): SongName {
        var t = title.replace(youtubeId, "").replace(noisyBrackets, " ")
        val withoutQuotes = t.replace(quoted, " ")
        if (withoutQuotes.isNotBlank()) t = withoutQuotes
        t = squash(t)
        val tag = artist?.trim().orEmpty().takeUnless { it == "<unknown>" }.orEmpty().replace(channelTail, "")
        val isChannel = channel.containsMatchIn(tag)
        val known = if (isChannel) "" else tag
        fun isTag(p: String) = tag.isNotEmpty() && normalize(p) == normalize(tag)
        // « Titre | Chaîne » : on garde ce qui n'est pas le compte.
        t = t.split(bar).filter { it.isNotBlank() }.let { l -> l.filterNot { isTag(it) || channel.containsMatchIn(it) }.ifEmpty { l } }.first()
        var parts = t.split(dash).filter { it.isNotBlank() }
        // « Artiste - Titre - Chaîne »
        if (parts.size > 2 && isTag(parts.last())) parts = parts.dropLast(1)
        // « Titre - Artiste » : le compte de l'artiste est à la fin. « Titre - Chaîne » : l'artiste reste inconnu.
        if (parts.size == 2 && isTag(parts[1]) && !isTag(parts[0])) return SongName(squash(parts[0]), known)
        if (parts.size > 2) parts = listOf(parts[0], t.split(dash, limit = 2)[1].let { rest -> if (isTag(rest.split(dash).last())) rest.split(dash).dropLast(1).joinToString(" - ") else rest })
        return if (parts.size == 2)
            SongName(squash(parts[1]), squash(parts[0]))
        else SongName(parts.firstOrNull()?.let(::squash)?.ifBlank { null } ?: t.ifBlank { title }, known)
    }

    /** Titre sans les invités, pour la recherche et la comparaison. */
    fun searchable(title: String): String =
        squash(title.replace(noisyBrackets, " ").replace(featuring, " ").replace(looseApostrophe, "$1")).ifBlank { title }

    fun mainArtist(artist: String): String =
        artist.split(Regex("\\s*(?:,|;|/|&|\\bx\\b|\\band\\b|\\bfeat\\.?|\\bft\\.?)\\s*", RegexOption.IGNORE_CASE))
            .firstOrNull { it.isNotBlank() }?.trim() ?: artist.trim()

    /** Forme comparable : sans accents, ponctuation ni casse. Garde les alphabets non latins. */
    fun normalize(s: String): String =
        Normalizer.normalize(s.replace("&", "and"), Normalizer.Form.NFKD)
            .lowercase().filter { it.isLetterOrDigit() }

    private fun squash(s: String) = s.trim().replace(Regex("\\s+"), " ").trim(' ', '-', '–', '—', '|')
}
