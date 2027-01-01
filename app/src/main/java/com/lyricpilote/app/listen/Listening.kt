package com.lyricpilote.app.listen

import com.lyricpilote.app.data.LyricsDoc
import com.lyricpilote.app.data.LyricsKind
import com.lyricpilote.app.data.Track

enum class Step { DOWNLOAD, LISTEN, SEARCH }

/** Où en est l'écoute, dit de la même façon partout. [progress] : du modèle pendant le téléchargement, du morceau pendant l'écoute. */
data class Listening(val step: Step, val progress: Float, val done: Int, val total: Int, val track: Track? = null, val size: Long = 0, val leftMs: Long? = null) {
    /** Faux tant que rien ne permet de chiffrer l'avancement : la barre défile au lieu de rester à zéro. */
    val measured: Boolean get() = step != Step.SEARCH && progress > 0f
    val title: String get() = when (step) {
        Step.DOWNLOAD -> "Téléchargement du modèle"
        Step.LISTEN -> "Écoute de ${track?.title.orEmpty()}"
        Step.SEARCH -> "Recherche des paroles de ${track?.title.orEmpty()}"
    }
    val detail: String get() = listOfNotNull(
        when {
            step == Step.DOWNLOAD && progress <= 0f -> "Connexion"
            step == Step.DOWNLOAD -> "${(progress * size / 1_000_000).toLong()} sur ${size / 1_000_000} Mo"
            step == Step.SEARCH -> "Presque fini"
            progress <= 0f -> "Le premier passage est le plus long"
            else -> "${(progress * 100).toInt()} %"
        },
        leftMs?.takeIf { measured }?.let(::left),
        "morceau ${done + 1} sur $total".takeIf { total > 1 && step != Step.DOWNLOAD }).joinToString(", ")

    companion object {
        fun left(ms: Long): String = if (ms < 60_000) "moins d'une minute" else "encore ${(ms + 30_000) / 60_000} min environ"
    }
}

/** Comment l'écoute s'est terminée. Reste affiché jusqu'à la suivante. [retry] : relancer reprend là où c'était. */
data class Outcome(val title: String, val detail: String, val retry: Boolean = false) {
    companion object {
        fun of(track: Track, doc: LyricsDoc): Outcome {
            val songs = doc.about.lines().filter { it.isNotBlank() }
            return when {
                songs.size == 1 -> Outcome("Paroles trouvées", "${track.title} : ${songs[0]}")
                songs.size > 1 -> Outcome("${songs.size} chansons trouvées", "${track.title} : ${songs.joinToString(" ; ")}")
                doc.kind == LyricsKind.SYNCED -> Outcome("Chanson non reconnue", "${track.title} affiche ce que le téléphone a entendu. Des mots peuvent être faux.")
                else -> Outcome("Pas de voix reconnue", "Essayez de chercher ${track.title} avec un autre titre, ou collez le texte.")
            }
        }
        fun of(done: Int, found: Int, failed: Int): Outcome = when {
            failed == done -> Outcome("Écoute impossible", if (done == 1) "Ce fichier n'a pas pu être lu." else "Ces fichiers n'ont pas pu être lus.")
            found == 0 -> Outcome("Écoute terminée", "Aucune voix reconnue dans ces $done morceaux.")
found == 1 -> Outcome("Écoute terminée", "1 morceau sur $done a maintenant ses paroles.")
            else -> Outcome("Écoute terminée", "$found morceaux sur $done ont maintenant leurs paroles.")
        }
    }
}
