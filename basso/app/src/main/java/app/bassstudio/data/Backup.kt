package app.bassstudio.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import app.bassstudio.core.Progress
import app.bassstudio.core.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * L'archivio: tutto quello che l'app ha imparato (brani, audio d'origine, cartelle, progressi
 * degli esercizi) in un file zip. Vive FUORI dall'app (Documenti/BassStudio), quindi sopravvive
 * a una disinstallazione e si porta su un altro telefono.
 */
object Backup {
    @Serializable
    data class Manifest(
        val version: Int = 1,
        val created: Long = 0,
        val songs: List<Song> = emptyList(),
        val progress: Map<String, Progress> = emptyMap(),
        val folders: Set<String> = emptySet(),
        val prefs: Map<String, String> = emptyMap(),
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    const val NAME = "BassStudio-archivio.zip"

    fun write(ctx: Context, out: OutputStream, songs: List<Song>, progress: Map<String, Progress>, folders: Set<String>, prefs: Map<String, String>) {
        val audioDir = File(ctx.filesDir, "audio")
        ZipOutputStream(out.buffered()).use { z ->
            z.putNextEntry(ZipEntry("archivio.json"))
            z.write(json.encodeToString(Manifest.serializer(), Manifest(1, System.currentTimeMillis(), songs, progress, folders, prefs)).toByteArray())
            z.closeEntry()
            // solo l'audio ancora usato da qualche brano
            val used = songs.mapNotNull { s -> s.source.takeIf { it.startsWith("file:") }?.substringAfterLast('/') }.toSet()
            audioDir.listFiles().orEmpty().filter { it.name in used }.forEach { f ->
                z.putNextEntry(ZipEntry("audio/" + f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
    }

    /** Legge un archivio: l'audio torna nella cartella dell'app, i percorsi dei brani si aggiornano. */
    fun read(ctx: Context, input: InputStream): Manifest {
        val audioDir = File(ctx.filesDir, "audio").apply { mkdirs() }
        var m: Manifest? = null
        ZipInputStream(input.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                when {
                    e.name == "archivio.json" -> m = json.decodeFromString(Manifest.serializer(), z.readBytes().decodeToString())
                    e.name.startsWith("audio/") && !e.name.contains("..") ->
                        File(audioDir, e.name.removePrefix("audio/")).outputStream().use { z.copyTo(it) }
                }
            }
        }
        val man = m ?: error("Il file non è un archivio di Bass Studio")
        return man.copy(songs = man.songs.map { s ->
            if (s.source.startsWith("file:")) s.copy(source = Uri.fromFile(File(audioDir, s.source.substringAfterLast('/'))).toString()) else s
        })
    }

    /** Copia automatica in Documenti/BassStudio (Android 10 e successivi). Restituisce dove, o null. */
    fun autoSave(ctx: Context, write: (OutputStream) -> Unit): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        val r = ctx.contentResolver
        val coll = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val rel = Environment.DIRECTORY_DOCUMENTS + "/BassStudio/"
        val existing = r.query(coll, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(NAME, rel), null)
            ?.use { c -> if (c.moveToFirst()) android.content.ContentUris.withAppendedId(coll, c.getLong(0)) else null }
        val uri = existing ?: r.insert(coll, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, NAME)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
        }) ?: return null
        r.openOutputStream(uri, "wt")?.use(write) ?: return null
        return "Documenti/BassStudio/$NAME"
    }
}
