package com.lyricpilote.app.core

data class Credit(val key: String, val name: String)

/** Qui chante quoi, seul ou à plusieurs. */
object Artists {
    private val sure = Regex("\\s*(?:,(?!\\s*the\\b)|;|/|\\b(?:feat|ft|featuring)\\b\\.?)\\s*", RegexOption.IGNORE_CASE)
    private val maybe = Regex("\\s+(?:&|x|and|et)\\s+", RegexOption.IGNORE_CASE)
    private val guests = Regex("[(\\[]?\\s*\\b(?:feat\\.?|ft\\.?|featuring|w/)\\s+([^()\\[\\]]+)", RegexOption.IGNORE_CASE)

    /**
     * La virgule sépare toujours. « & » ne sépare que si l'un des deux chante aussi sans l'autre dans la bibliothèque :
     * « Forrest Frank & JVKE » donne deux artistes, « LOST & FOUND » reste un groupe.
     */
    fun of(songs: List<Pair<String, String>>): List<List<Credit>> {
        val pieces = songs.map { (title, artist) -> (artist.split(sure) + guests.findAll(title).flatMap { it.groupValues[1].split(sure) }).map { it.trim() }.filter { it.isNotEmpty() } }
        val alone = pieces.flatten().filter { !maybe.containsMatchIn(it) }.map(Titles::normalize).toHashSet()
        val names = pieces.map { l -> l.flatMap { p -> p.split(maybe).takeIf { parts -> parts.any { Titles.normalize(it) in alone } } ?: listOf(p) } }
        // Une seule orthographe par artiste : la plus fréquente, donc « Forrest Frank » plutôt que « FORREST FRANK ».
        val spelling = names.flatten().groupBy(Titles::normalize).mapValues { (_, l) -> l.groupingBy { it }.eachCount().maxBy { it.value }.key }
        return names.map { l -> l.map(Titles::normalize).filter { it.isNotEmpty() }.distinct().map { Credit(it, spelling.getValue(it)) } }
    }
}
