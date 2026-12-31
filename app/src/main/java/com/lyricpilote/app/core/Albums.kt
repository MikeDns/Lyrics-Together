package com.lyricpilote.app.core

/** Un morceau à classer : [tagged] vient du fichier, [seen] sont les albums cités par le service de paroles. */
data class ToSort(val key: String, val title: String, val artist: String, val tagged: String, val seen: List<String>)

/**
 * Le service de paroles cite souvent dix albums pour un titre : le vrai, le single, des compilations de fans.
 * On retient celui que d'autres morceaux du téléphone partagent, en commençant par les albums déjà étiquetés.
 */
object Albums {
    private val edition = Regex("\\s*(?:[-–]\\s*(?:single|ep)|[(\\[][^()\\[\\]]*\\b(?:deluxe|ep|cds|single|edition|version|clean|explicit)\\b[^()\\[\\]]*[)\\]])\\s*$", RegexOption.IGNORE_CASE)
    private val fanMade get() = Rules.current.fanMade

    fun clean(name: String) = name.replace(edition, "").trim()

    fun choose(songs: List<ToSort>): Map<String, String> {
        val spelling = HashMap<String, String>()
        val tagged = HashSet<Pair<String, String>>()
        val sharedBy = HashMap<Pair<String, String>, MutableSet<String>>()
        fun artist(s: ToSort) = Titles.normalize(Titles.mainArtist(s.artist))
        val options = songs.associate { s ->
            val a = artist(s)
            if (s.tagged.isNotEmpty()) {
                val n = Titles.normalize(clean(s.tagged))
                tagged += a to n; spelling[n] = clean(s.tagged)
            }
            s.key to s.seen.map(::clean).filter { it.isNotEmpty() && !fanMade.containsMatchIn(it) }.mapNotNull { name ->
                val n = Titles.normalize(name)
                // Un « album » au nom de l'artiste, même mal écrit, est un dossier fourre-tout.
                if (n.isEmpty() || a.isNotEmpty() && (a in n || Matcher.similarity(a, n) > .8)) null else { if (n !in spelling) spelling[n] = name; n }
            }.groupingBy { it }.eachCount()
        }
        for (s in songs) for (n in options.getValue(s.key).keys) sharedBy.getOrPut(artist(s) to n) { HashSet() } += Titles.normalize(s.title)
        return songs.filter { it.tagged.isEmpty() }.mapNotNull { s ->
            val a = artist(s)
            val seen = options.getValue(s.key)
            fun known(n: String) = a to n in tagged && n != Titles.normalize(s.title)
            fun songsIn(n: String) = sharedBy[a to n]?.size ?: 0
            seen.keys.filter { known(it) || songsIn(it) >= 2 }
                .maxWithOrNull(compareBy({ known(it) }, ::songsIn, { seen.getValue(it) }))?.let { s.key to spelling.getValue(it) }
        }.toMap()
    }
}
