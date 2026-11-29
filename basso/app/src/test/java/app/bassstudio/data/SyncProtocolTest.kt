package app.bassstudio.data

import app.bassstudio.core.Progress
import app.bassstudio.core.Song
import app.bassstudio.core.SyncState
import app.bassstudio.core.Tunings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files

/** Due «dispositivi» veri, con due cartelle e un socket fra loro: lo scambio deve lasciarli identici. */
class SyncProtocolTest {
    private val t = Tunings.standard(4).strings

    @Test fun twoDevicesEndUpEqual() {
        val dirA = Files.createTempDirectory("tel").toFile(); val dirB = Files.createTempDirectory("tab").toFile()
        File(dirA, "giro.mp3").writeBytes(ByteArray(300_000) { (it % 251).toByte() }) // audio solo sul telefono
        val a = SyncState("Telefono|aaa", listOf(Song("s1", "Giro", t, modified = 10, source = "file:///x/audio/giro.mp3", folder = "Band")),
            mapOf("t-crom" to Progress(best = 80, sessions = 3, lastDay = 5)), setOf("Band"), deletedSongs = mapOf("s3" to 50), audio = setOf("giro.mp3"))
        val b = SyncState("Tablet|bbb", listOf(Song("s2", "Lezione", t, modified = 20), Song("s3", "Cancellato sul telefono", t, modified = 30)),
            mapOf("t-crom" to Progress(best = 90, sessions = 2, lastDay = 9)), setOf("Lezioni"))
        var gotA: SyncState? = null; var gotB: SyncState? = null
        val server = ServerSocket(0)
        val tb = Thread { server.accept().let { SyncProtocol.session(it, false, b, dirB, { m -> gotB = m }, ::println) } }.apply { start() }
        val peer = SyncProtocol.session(Socket("127.0.0.1", server.localPort), true, a, dirA, { m -> gotA = m }, ::println)
        tb.join(10_000); server.close()
        assertEquals("bbb", peer)
        assertEquals(gotA!!.songs, gotB!!.songs)
        assertEquals(listOf("s1", "s2"), gotA!!.songs.map { it.id }) // s3: cancellato sul telefono (50) dopo l'ultima modifica sul tablet (30)
        assertEquals(setOf("Band", "Lezioni"), gotB!!.folders)
        assertEquals(90, gotA!!.progress.getValue("t-crom").best)
        val copied = File(dirB, "giro.mp3")
        assertTrue(copied.exists())
        assertTrue(copied.readBytes().contentEquals(File(dirA, "giro.mp3").readBytes()))
    }
}
