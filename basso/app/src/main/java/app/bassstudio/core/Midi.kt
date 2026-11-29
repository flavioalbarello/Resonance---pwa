package app.bassstudio.core

import java.io.ByteArrayOutputStream

/** Suoni General MIDI: Android li suona col suo sintetizzatore interno (lo stesso delle suonerie). */
enum class Voice(val label: String, val program: Int) {
    FINGER("Basso elettrico (dita)", 33),
    PICK("Basso elettrico (plettro)", 34),
    FRETLESS("Basso fretless", 35),
    UPRIGHT("Contrabbasso", 32),
    PIANO("Pianoforte", 0),
    SYNTH("Sintetizzato (senza MIDI)", -1),
}

/**
 * Un brano come file MIDI (formato 0). Il tempo è già moltiplicato per la velocità di studio:
 * così rallentare non dipende da quello che il lettore del telefono sa fare.
 */
object MidiWriter {
    const val PPQ = 480
    private const val SIXTEENTH = PPQ / 4

    data class Result(val bytes: ByteArray, val countInTicks: Int, val secondsPerTick: Double)

    fun write(song: Song, voice: Voice, speed: Double = 1.0, click: Boolean = false, countIn: Boolean = false, fromIndex: Int = 0): Result {
        val bpm = song.bpm * speed
        val events = mutableListOf<Triple<Int, Int, ByteArray>>() // (tempo assoluto, ordine, dati)
        val ticksIn = if (countIn) song.measureTicks else 0
        var t = ticksIn
        song.events.drop(fromIndex).forEach { e ->
            val n = e.note
            if (n != null) {
                val on = t * SIXTEENTH
                // staccato leggerissimo: le note ripetute restano distinte
                val off = (t + e.dur) * SIXTEENTH - 12
                events += Triple(on, 1, byteArrayOf(0x90.toByte(), n.midi.toByte(), 100))
                events += Triple(off, 0, byteArrayOf(0x80.toByte(), n.midi.toByte(), 0))
            }
            t += e.dur
        }
        val total = t
        if (click || countIn) {
            val beat = 16 / song.beatUnit
            var k = 0
            val end = if (click) total else ticksIn
            while (k < end) {
                val accent = Math.floorMod(k - ticksIn, song.measureTicks) == 0
                val note = if (accent) 76 else 77 // legnetti acuto/basso
                events += Triple(k * SIXTEENTH, 1, byteArrayOf(0x99.toByte(), note.toByte(), if (accent) 110 else 80))
                events += Triple(k * SIXTEENTH + 60, 0, byteArrayOf(0x89.toByte(), note.toByte(), 0))
                k += beat
            }
        }
        events.sortWith(compareBy({ it.first }, { it.second }))
        val track = ByteArrayOutputStream()
        fun vlq(v: Int) {
            var x = v; val buf = ArrayList<Int>()
            buf += x and 0x7F; x = x shr 7
            while (x > 0) { buf += (x and 0x7F) or 0x80; x = x shr 7 }
            buf.reversed().forEach { track.write(it) }
        }
        val usPerQuarter = (60_000_000 / bpm).toInt()
        vlq(0); track.write(byteArrayOf(0xFF.toByte(), 0x51, 3, (usPerQuarter shr 16).toByte(), (usPerQuarter shr 8).toByte(), usPerQuarter.toByte()))
        vlq(0); track.write(byteArrayOf(0xC0.toByte(), voice.program.coerceAtLeast(0).toByte()))
        vlq(0); track.write(byteArrayOf(0xB0.toByte(), 7, 120)) // volume
        var last = 0
        events.forEach { (time, _, data) -> vlq(time - last); track.write(data); last = time }
        // coda: lascia suonare l'ultima nota
        vlq(PPQ); track.write(byteArrayOf(0xFF.toByte(), 0x2F, 0))
        val body = track.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("MThd".toByteArray()); out.write(int32(6)); out.write(byteArrayOf(0, 0, 0, 1, (PPQ shr 8).toByte(), PPQ.toByte()))
        out.write("MTrk".toByteArray()); out.write(int32(body.size)); out.write(body)
        return Result(out.toByteArray(), ticksIn, 60.0 / bpm / 4)
    }

    private fun int32(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
}
