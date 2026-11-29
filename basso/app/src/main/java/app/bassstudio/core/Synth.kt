package app.bassstudio.core

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Basso sintetico (Karplus-Strong) e metronomo, per riascoltare quello che si è scritto. */
object Synth {
    data class Rendered(val pcm: ShortArray, val sampleRate: Int, val tickStarts: IntArray)

    fun render(song: Song, sr: Int = 44100, speed: Double = 1.0, click: Boolean = false, countIn: Boolean = false, seed: Int = 1): Rendered {
        val sixteenth = 60.0 / (song.bpm * speed) / 4
        val ticksIn = if (countIn) song.measureTicks else 0
        val totalTicks = song.totalTicks + ticksIn
        val len = ((totalTicks * sixteenth + 1.2) * sr).toInt()
        val buf = FloatArray(len)
        val rnd = java.util.Random(seed.toLong())
        var t = ticksIn
        val starts = IntArray(song.events.size)
        song.events.forEachIndexed { i, e ->
            starts[i] = (t * sixteenth * sr).toInt()
            val n = e.note
            if (n != null) pluck(buf, starts[i], (e.dur * sixteenth * sr).toInt(), Pitch.frequency(n.midi.toDouble()), sr, rnd)
            t += e.dur
        }
        if (click || countIn) {
            val beatTicks = 16 / song.beatUnit
            var k = 0
            val clickEnd = if (click) totalTicks else ticksIn
            while (k < clickEnd) {
                val accent = (k - ticksIn).mod(song.measureTicks) == 0
                tick(buf, (k * sixteenth * sr).toInt(), sr, if (accent) 1760.0 else 1320.0)
                k += beatTicks
            }
        }
        var peak = 0.0001f
        for (v in buf) if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
        val g = 0.85f / maxOf(peak, 0.5f)
        return Rendered(ShortArray(len) { (buf[it] * g * 32767).toInt().coerceIn(-32768, 32767).toShort() }, sr, starts)
    }

    private fun pluck(buf: FloatArray, start: Int, dur: Int, freq: Double, sr: Int, rnd: java.util.Random) {
        val period = (sr / freq).toInt().coerceAtLeast(2)
        val line = FloatArray(period) { (rnd.nextFloat() * 2 - 1) }
        // un po' più scuro: media sulla eccitazione
        for (k in 1 until period) line[k] = (line[k] + line[k - 1]) * 0.5f
        val ring = dur + (0.05 * sr).toInt()
        var idx = 0
        val decay = 0.996f
        for (i in 0 until ring) {
            val p = start + i
            if (p >= buf.size) break
            val nxt = (idx + 1) % period
            val v = line[idx]
            line[idx] = (v + line[nxt]) * 0.5f * decay
            val env = if (i > dur) exp(-(i - dur) / (0.012 * sr)).toFloat() else 1f
            val attack = if (i < 40) i / 40f else 1f
            buf[p] += v * env * attack * 0.9f
            idx = nxt
        }
    }

    private fun tick(buf: FloatArray, start: Int, sr: Int, f: Double) {
        val n = (0.03 * sr).toInt()
        for (i in 0 until n) {
            val p = start + i; if (p >= buf.size) break
            buf[p] += (sin(2 * PI * f * i / sr) * exp(-i / (0.006 * sr)) * 0.35).toFloat()
        }
    }
}
