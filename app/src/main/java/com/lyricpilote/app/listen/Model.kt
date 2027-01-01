package com.lyricpilote.app.listen

import android.content.Context
import com.lyricpilote.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Piece(val name: String, val path: String, val size: Long, val sha256: String)

/** Whisper (OpenAI, licence MIT), converti pour sherpa-onnx. La version est figée et chaque fichier vérifié. */
enum class Model(val label: String, private val repo: String, private val commit: String, val pieces: List<Piece>) {
    PRECISE("Précis", "sherpa-onnx-whisper-small", "8f3c18b358db4d1f2fc1eae49d75cd20989e4309", listOf(
        Piece("encoder", "small-encoder.int8.onnx", 112_442_483, "4cbe7b22fa9026b843b60a68640c747de05bafb1a11b57edc0e66c232d9f33a9"),
        Piece("decoder", "small-decoder.int8.onnx", 262_226_114, "acad50b5c782696e91b55914cc5ab4f756f1532f76e22aa6fc615f39fb69a8ee"),
        Piece("tokens", "small-tokens.txt", 816_730, "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126"))),
    LIGHT("Léger", "sherpa-onnx-whisper-base", "bb53ee204431c90d314c1cc08d28d23e5b7927cc", listOf(
        Piece("encoder", "base-encoder.int8.onnx", 29_120_534, "0b8fb1304b6109976038efff5ace81720e00386f3ff6b54ee8c75291ca0a1e11"),
        Piece("decoder", "base-decoder.int8.onnx", 130_672_026, "9759d217388a01b3a4c7c15533201067b48ae819c4daafc8624e64b9409dc02d"),
        Piece("tokens", "base-tokens.txt", 816_730, "b34b360dbb493e781e479794586d661700670d65564001f23024971d1f2fa126")));

    val size get() = pieces.sumOf { it.size }
    fun url(p: Piece, host: String) = "$host/csukuangfj/$repo/resolve/$commit/${p.path}"
}

class Models(context: Context, private val host: String = "https://huggingface.co") {
    /** Hors de la sauvegarde Android : le modèle se retélécharge. */
    private val root = File(context.noBackupFilesDir, "ecoute")
    fun dir(m: Model) = File(root, m.name.lowercase())
    fun installed(): Model? = Model.entries.find { m -> m.pieces.all { File(dir(m), it.name).length() == it.size } }
    /** Ce qu'un téléchargement interrompu a déjà laissé : il reprendra de là. */
    fun received(): Map<Model, Long> = Model.entries.associateWith { m -> m.pieces.sumOf { p -> maxOf(File(dir(m), p.name).length(), File(dir(m), p.name + ".part").length()).coerceAtMost(p.size) } }.filterValues { it > 0 }
    fun delete() { root.deleteRecursively() }

    /** Reprend là où une coupure l'a laissé. Lève IOException si un fichier n'est pas celui attendu. */
    suspend fun download(m: Model, pieces: List<Piece> = m.pieces, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        val dir = dir(m).apply { mkdirs() }
        val total = pieces.sumOf { it.size }.coerceAtLeast(1)
        if (dir.usableSpace < total + 50_000_000) throw NoRoom()
        var before = 0L
        for (p in pieces) {
            val done = File(dir, p.name)
            if (done.length() != p.size) {
                val part = File(dir, p.name + ".part")
                if (part.length() >= p.size) part.delete()
                val c = (URL(m.url(p, host)).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000; readTimeout = 30_000
                    setRequestProperty("User-Agent", "LyricsTogether/${BuildConfig.VERSION_NAME}")
                    if (part.length() > 0) setRequestProperty("Range", "bytes=${part.length()}-")
                }
                try {
                    val code = c.responseCode
                    if (code != 200 && code != 206) throw IOException("Réponse $code")
                    c.inputStream.use { input -> java.io.FileOutputStream(part, code == 206).use { o ->
                        val buffer = ByteArray(128 * 1024)
                        var size = if (code == 206) part.length() else 0L
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            size += n
                            if (size > p.size) { part.delete(); throw IOException("Fichier trop long") }
                            o.write(buffer, 0, n); progress((before + size).toFloat() / total)
                        }
                    } }
                } finally { c.disconnect() }
                if (part.length() < p.size) throw IOException("Téléchargement interrompu")
                if (sha256(part) != p.sha256) { part.delete(); throw IOException("Fichier abîmé") }
                if (!part.renameTo(done)) throw IOException("Écriture impossible")
            }
            before += p.size
        }
        // Un seul modèle à la fois sur le téléphone.
        Model.entries.filter { it != m }.forEach { dir(it).deleteRecursively() }
    }

    private fun sha256(f: File): String {
        val sum = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(128 * 1024); while (true) { val n = i.read(b); if (n < 0) break; sum.update(b, 0, n) } }
        return sum.digest().joinToString("") { "%02x".format(it) }
    }

    class NoRoom : IOException("Pas assez de place")
}
