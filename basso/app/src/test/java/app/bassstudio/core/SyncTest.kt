package app.bassstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTest {
    private val t4 = Tunings.standard(4).strings
    private fun song(id: String, title: String, modified: Long, folder: String = "", source: String = "") =
        Song(id, title, t4, modified = modified, folder = folder, source = source)

    @Test fun newestVersionWinsAndMergeIsSymmetric() {
        val phone = SyncState(songs = listOf(song("a", "A telefono", 200), song("b", "Solo telefono", 100)))
        val tablet = SyncState(songs = listOf(song("a", "A tablet", 150), song("c", "Solo tablet", 120)))
        val m1 = SyncMerge.merge(phone, tablet)
        val m2 = SyncMerge.merge(tablet, phone)
        assertEquals(m1.songs, m2.songs)
        assertEquals(listOf("a", "b", "c"), m1.songs.map { it.id })
        assertEquals("A telefono", m1.songs.first { it.id == "a" }.title)
    }

    @Test fun deletionsPropagateButLaterEditsSurvive() {
        val phone = SyncState(deletedSongs = mapOf("a" to 300, "b" to 300))
        val tablet = SyncState(songs = listOf(song("a", "vecchio", 200), song("b", "modificato dopo", 400)))
        val m = SyncMerge.merge(phone, tablet)
        assertEquals(listOf("b"), m.songs.map { it.id }) // «a» resta cancellato, «b» era stato ripreso dopo
        // e la lapide viaggia: alla sincronizzazione seguente il tablet non lo rimanda
        assertEquals(300L, m.deletedSongs["a"])
    }

    @Test fun foldersUnionAndDeletion() {
        val phone = SyncState(folders = setOf("Band", "Lezioni"), deletedFolders = mapOf("Vecchia" to 500))
        val tablet = SyncState(folders = setOf("Vecchia", "Concerto"), songs = listOf(song("x", "in vecchia", 100, folder = "Vecchia")))
        val m = SyncMerge.merge(phone, tablet)
        assertEquals(setOf("Band", "Lezioni", "Concerto"), m.folders)
        assertEquals("", m.songs.single().folder) // il brano esce dalla cartella cancellata, non sparisce
    }

    @Test fun progressKeepsTheBest() {
        val a = SyncState(progress = mapOf("t-crom" to Progress(best = 80, sessions = 5, lastParam = 1, lastDay = 10)))
        val b = SyncState(progress = mapOf("t-crom" to Progress(best = 72, sessions = 7, lastParam = 5, lastDay = 20)))
        val p = SyncMerge.merge(a, b).progress.getValue("t-crom")
        assertEquals(80, p.best); assertEquals(7, p.sessions); assertEquals(5, p.lastParam)
    }

    @Test fun onlyNeededAudioTravels() {
        val phone = SyncState(songs = listOf(song("a", "a", 1, source = "file:///x/audio/uno.mp3")), audio = setOf("uno.mp3", "orfano.mp3"))
        val tablet = SyncState(audio = emptySet())
        val m = SyncMerge.merge(phone, tablet)
        assertEquals(setOf("uno.mp3"), SyncMerge.audioToSend(phone, tablet, m))
        assertTrue(SyncMerge.audioToSend(tablet, phone, m).isEmpty())
    }
}
