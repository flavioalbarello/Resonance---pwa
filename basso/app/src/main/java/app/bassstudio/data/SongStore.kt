package app.bassstudio.data

import android.content.Context
import app.bassstudio.core.Song
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** I brani sono file JSON nella memoria dell'app: uno per brano, leggibili e trasportabili. */
class SongStore(context: Context) {
    private val dir = File(context.filesDir, "songs").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    fun list(): List<Song> = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        .mapNotNull { runCatching { json.decodeFromString(Song.serializer(), it.readText()) }.getOrNull() }
        .sortedByDescending { it.modified }

    fun load(id: String): Song? = File(dir, "$id.json").takeIf { it.exists() }
        ?.let { runCatching { json.decodeFromString(Song.serializer(), it.readText()) }.getOrNull() }

    /** Scrive prima su un file temporaneo e poi lo sostituisce: un'interruzione non lascia un brano a metà. */
    fun save(song: Song): Song {
        val s = if (song.id.isEmpty()) song.copy(id = UUID.randomUUID().toString()) else song
        val stamped = s.copy(modified = System.currentTimeMillis())
        val tmp = File(dir, "${stamped.id}.tmp")
        tmp.writeText(json.encodeToString(Song.serializer(), stamped))
        if (!tmp.renameTo(File(dir, "${stamped.id}.json"))) {
            File(dir, "${stamped.id}.json").writeText(tmp.readText()); tmp.delete()
        }
        return stamped
    }

    /** Per il ripristino: stessa identità e stessa data, nessun timbro nuovo. */
    fun saveKeepingTime(song: Song) {
        File(dir, "${song.id}.json").writeText(json.encodeToString(Song.serializer(), song))
    }

    fun delete(id: String) { File(dir, "$id.json").delete() }

    fun duplicate(song: Song): Song = save(song.copy(id = "", title = song.title + " (copia)"))
}
