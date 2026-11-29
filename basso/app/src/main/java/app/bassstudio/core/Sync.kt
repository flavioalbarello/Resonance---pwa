package app.bassstudio.core

import kotlinx.serialization.Serializable

/**
 * Lo stato da allineare fra due dispositivi. Le cancellazioni sono «lapidi» con la data: senza,
 * un brano cancellato sul telefono tornerebbe dal tablet alla sincronizzazione seguente.
 */
@Serializable
data class SyncState(
    val device: String = "",
    val songs: List<Song> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    val folders: Set<String> = emptySet(),
    val deletedSongs: Map<String, Long> = emptyMap(),
    val deletedFolders: Map<String, Long> = emptyMap(),
    /** Nomi dei file audio presenti (sono nomi unici: un file non cambia mai, si aggiunge). */
    val audio: Set<String> = emptySet(),
)

object SyncMerge {
    /**
     * Unione simmetrica: merge(a, b) e merge(b, a) danno lo stesso risultato, così i due
     * dispositivi arrivano allo stesso stato senza dover decidere chi comanda.
     */
    fun merge(a: SyncState, b: SyncState): SyncState {
        val deletedSongs = (a.deletedSongs.keys + b.deletedSongs.keys).associateWith { maxOf(a.deletedSongs[it] ?: 0, b.deletedSongs[it] ?: 0) }
        val byId = (a.songs + b.songs).groupBy { it.id }
        val songs = byId.values.map { versions ->
            // la versione modificata più di recente; a parità, una scelta stabile
            versions.maxWith(compareBy<Song>({ it.modified }, { it.hashCode() }))
        }.filter { s -> s.modified > (deletedSongs[s.id] ?: Long.MIN_VALUE) }.sortedBy { it.id }
        val progress = (a.progress.keys + b.progress.keys).associateWith { k ->
            val x = a.progress[k]; val y = b.progress[k]
            when {
                x == null -> y!!
                y == null -> x
                else -> Progress(best = maxOf(x.best, y.best), sessions = maxOf(x.sessions, y.sessions),
                    lastParam = if (x.lastDay >= y.lastDay) x.lastParam else y.lastParam, lastDay = maxOf(x.lastDay, y.lastDay))
            }
        }
        val deletedFolders = (a.deletedFolders.keys + b.deletedFolders.keys).associateWith { maxOf(a.deletedFolders[it] ?: 0, b.deletedFolders[it] ?: 0) }
        // una cartella cancellata resta cancellata, a meno che contenga un brano modificato dopo
        val folders = (a.folders + b.folders + songs.map { it.folder }.filter { it.isNotEmpty() }).filter { f ->
            val del = deletedFolders[f] ?: return@filter true
            songs.any { it.folder == f && it.modified > del }
        }.toSet()
        val cleanedSongs = songs.map { if (it.folder.isNotEmpty() && it.folder !in folders) it.copy(folder = "") else it }
        return SyncState("", cleanedSongs, progress, folders, deletedSongs, deletedFolders, a.audio + b.audio)
    }

    /** I file audio che servono all'altro: usati da un brano dello stato unito, presenti qui, assenti là. */
    fun audioToSend(mine: SyncState, theirs: SyncState, merged: SyncState): Set<String> {
        val used = merged.songs.mapNotNull { s -> s.source.takeIf { it.startsWith("file:") }?.substringAfterLast('/') }.toSet()
        return used intersect mine.audio subtract theirs.audio
    }
}
