package app.bassstudio.data

import app.bassstudio.core.SyncMerge
import app.bassstudio.core.SyncState
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.Socket

/** Il protocollo della sincronizzazione, senza nulla di Android: si prova sulla JVM con due socket. */
object SyncProtocol {
    private const val MAGIC = "BASSSYNC1"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Il dialogo: chi chiama manda per primo; chi risponde riceve per primo. Niente stalli. */
    fun session(sock: Socket, client: Boolean, mine: SyncState, audioDir: File, apply: (SyncState) -> Unit, log: (String) -> Unit): String? {
        var peer: String? = null
        sock.use { s ->
            runCatching {
                s.soTimeout = 30_000
                val input = DataInputStream(s.getInputStream().buffered())
                val out = DataOutputStream(s.getOutputStream().buffered())
                val theirs: SyncState
                if (client) {
                    out.writeUTF(MAGIC); sendJson(out, mine); out.flush()
                    require(input.readUTF() == MAGIC) { "l'altro non è Bass Studio" }
                    theirs = readJson(input)
                } else {
                    require(input.readUTF() == MAGIC) { "l'altro non è Bass Studio" }
                    theirs = readJson(input)
                    out.writeUTF(MAGIC); sendJson(out, mine); out.flush()
                }
                log("Collegato a ${theirs.device.substringBefore('|')}: ${theirs.songs.size} brani là, ${mine.songs.size} qui")
                val merged = SyncMerge.merge(mine, theirs)
                val toSend = SyncMerge.audioToSend(mine, theirs, merged)
                val received: Int
                if (client) { sendFiles(out, toSend, audioDir); received = readFiles(input, audioDir) } else { received = readFiles(input, audioDir); sendFiles(out, toSend, audioDir) }
                apply(merged)
                peer = theirs.device.substringAfter('|')
                val before = mine.songs.associateBy { it.id }
                val newHere = merged.songs.count { before[it.id] == null }
                val updated = merged.songs.count { b -> before[b.id]?.let { it.modified < b.modified } == true }
                val removed = mine.songs.count { m -> merged.songs.none { it.id == m.id } }
                log("✓ Fatto con ${theirs.device.substringBefore('|')}: $newHere brani nuovi, $updated aggiornati, $removed tolti · audio: ${toSend.size} inviati, $received ricevuti")
            }.onFailure { log("Sincronizzazione interrotta: ${it.message}") }
        }
        return peer
    }

    private fun sendJson(out: DataOutputStream, st: SyncState) {
        val b = json.encodeToString(SyncState.serializer(), st).toByteArray()
        out.writeInt(b.size); out.write(b)
    }

    private fun readJson(input: DataInputStream): SyncState {
        val n = input.readInt(); require(n in 0..50_000_000) { "dati non validi" }
        val b = ByteArray(n); input.readFully(b)
        return json.decodeFromString(SyncState.serializer(), b.decodeToString())
    }

    private fun sendFiles(out: DataOutputStream, names: Set<String>, audioDir: File) {
        val files = names.map { File(audioDir, it) }.filter { it.exists() }
        out.writeInt(files.size)
        files.forEach { f -> out.writeUTF(f.name); out.writeLong(f.length()); f.inputStream().use { it.copyTo(out) } }
        out.flush()
    }

    private fun readFiles(input: DataInputStream, audioDir: File): Int {
        val n = input.readInt()
        repeat(n) {
            val name = input.readUTF().substringAfterLast('/').substringAfterLast('\\')
            require(name.isNotBlank() && !name.startsWith(".")) { "nome di file non valido" }
            var left = input.readLong()
            val tmp = File(audioDir, "$name.part")
            tmp.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (left > 0) {
                    val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    require(r > 0) { "trasferimento interrotto" }
                    o.write(buf, 0, r); left -= r
                }
            }
            tmp.renameTo(File(audioDir, name))
        }
        return n
    }
}
