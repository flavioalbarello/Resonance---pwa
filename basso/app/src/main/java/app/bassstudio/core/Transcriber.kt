package app.bassstudio.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Audio di basso isolato → note. Il basso suona una nota per volta: basta un rilevatore di
 * altezza (YIN, de Cheveigné & Kawahara 2002) fotogramma per fotogramma, poi si raggruppano i
 * fotogrammi in note e si quantizzano sulla griglia dei sedicesimi.
 */
object Transcriber {
    const val SR = 11025

    data class Frame(val time: Double, val midi: Double?, val rms: Double, val clarity: Double)
    data class RawNote(val start: Double, val end: Double, val midi: Int, val level: Double = 1.0)
    data class Settings(
        val lowestMidi: Int = 18,
        val highestMidi: Int = 79,
        val threshold: Double = 0.15,
        val silenceDb: Double = -40.0,
        val minNoteSec: Double = 0.08,
        /** La nota finisce quando scende sotto questa frazione del suo picco: è ciò che fa vedere le pause. */
        val release: Double = 0.2,
    )
    data class Result(val frames: List<Frame>, val notes: List<RawNote>, val bpm: Double, val offset: Double)

    /** Mono a qualunque frequenza → mono a SR, con passa-basso (al basso servono poche centinaia di Hz). */
    fun resample(x: FloatArray, sr: Int): FloatArray {
        if (sr == SR) return x
        // passa-basso a ~ 2 kHz (biquad), poi interpolazione lineare
        val f = lowpass(x, sr, 2000.0)
        val ratio = sr.toDouble() / SR
        val n = (x.size / ratio).toInt()
        return FloatArray(n) { i ->
            val p = i * ratio; val k = p.toInt(); val fr = (p - k).toFloat()
            if (k + 1 < f.size) f[k] * (1 - fr) + f[k + 1] * fr else f[min(k, f.size - 1)]
        }
    }

    private fun lowpass(x: FloatArray, sr: Int, fc: Double): FloatArray {
        var y = x
        repeat(2) { // due passaggi: 24 dB/ottava
            val w = 2 * PI * fc / sr; val q = 0.7071; val alpha = sin(w) / (2 * q); val cw = cos(w)
            val b0 = (1 - cw) / 2; val b1 = 1 - cw; val b2 = (1 - cw) / 2
            val a0 = 1 + alpha; val a1 = -2 * cw; val a2 = 1 - alpha
            val o = FloatArray(y.size)
            var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
            for (i in y.indices) {
                val xi = y[i].toDouble()
                val yi = (b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2) / a0
                o[i] = yi.toFloat(); x2 = x1; x1 = xi; y2 = y1; y1 = yi
            }
            y = o
        }
        return y
    }

    fun analyze(x: FloatArray, st: Settings = Settings(), progress: (Float) -> Unit = {}): List<Frame> {
        val minF = Pitch.frequency(st.lowestMidi - 0.6)
        val maxLag = (SR / minF).toInt() + 2
        val w = max(256, maxLag) // finestra d'integrazione
        val frameLen = w + maxLag
        val hop = 110 // ~10 ms
        var fft = 1; while (fft < frameLen + w) fft *= 2
        val minLag = max(2, (SR / Pitch.frequency(st.highestMidi + 0.6)).toInt())
        val out = ArrayList<Frame>()
        val re = DoubleArray(fft); val im = DoubleArray(fft)
        val re2 = DoubleArray(fft); val im2 = DoubleArray(fft)
        val d = DoubleArray(maxLag + 1)
        val prefix = DoubleArray(frameLen + 1)
        var start = 0
        val total = max(1, x.size - frameLen)
        while (start + frameLen <= x.size) {
            // energia (RMS sulla finestra centrale)
            for (i in 0 until frameLen) prefix[i + 1] = prefix[i] + x[start + i].toDouble() * x[start + i]
            val rms = sqrt(prefix[w] / w)
            // autocorrelazione incrociata via FFT: c(τ) = Σ x[j] x[j+τ], j < w
            java.util.Arrays.fill(re, 0.0); java.util.Arrays.fill(im, 0.0)
            java.util.Arrays.fill(re2, 0.0); java.util.Arrays.fill(im2, 0.0)
            for (i in 0 until w) re[i] = x[start + i].toDouble()
            for (i in 0 until frameLen) re2[i] = x[start + i].toDouble()
            Fft.transform(re, im, false); Fft.transform(re2, im2, false)
            for (k in 0 until fft) { // conj(A) * X
                val a = re[k]; val b = -im[k]; val c = re2[k]; val e = im2[k]
                re[k] = a * c - b * e; im[k] = a * e + b * c
            }
            Fft.transform(re, im, true)
            // differenza e media cumulativa normalizzata
            d[0] = 1.0
            var running = 0.0
            for (tau in 1..maxLag) {
                val e0 = prefix[w]; val et = prefix[tau + w] - prefix[tau]
                val diff = e0 + et - 2 * re[tau]
                running += diff
                d[tau] = if (running > 0) diff * tau / running else 1.0
            }
            var tau = -1
            var t = minLag
            while (t <= maxLag) {
                if (d[t] < st.threshold) {
                    while (t + 1 <= maxLag && d[t + 1] < d[t]) t++
                    tau = t; break
                }
                t++
            }
            if (tau < 0) { // nessuno sotto soglia: minimo globale, solo se abbastanza chiaro
                var best = minLag
                for (k in minLag..maxLag) if (d[k] < d[best]) best = k
                if (d[best] < 0.35) tau = best
            }
            var midi: Double? = null; var clarity = 0.0
            if (tau > 0) {
                clarity = 1 - d[tau]
                val betterTau = if (tau in 1 until maxLag) {
                    val s0 = d[tau - 1]; val s1 = d[tau]; val s2 = d[tau + 1]
                    val den = s0 + s2 - 2 * s1
                    if (abs(den) > 1e-12) tau + (s0 - s2) / (2 * den) else tau.toDouble()
                } else tau.toDouble()
                midi = Pitch.midiOf(SR / betterTau)
            }
            out += Frame((start + w / 2.0) / SR, midi, rms, clarity)
            start += hop
            if (out.size % 200 == 0) progress(start.toFloat() / total)
        }
        // silenzio relativo al picco
        val peak = out.maxOfOrNull { it.rms } ?: 0.0
        val floor = peak * Math.pow(10.0, st.silenceDb / 20)
        return out.map { if (it.rms < floor || it.rms < 1e-4) it.copy(midi = null) else it }
    }

    /** Fotogrammi → note: mediana, correzione d'ottava, cambio d'altezza o nuovo attacco = nota nuova. */
    fun segment(frames: List<Frame>, st: Settings = Settings()): List<RawNote> {
        if (frames.isEmpty()) return emptyList()
        val n = frames.size
        val m = Array(n) { frames[it].midi }
        // salti d'ottava isolati
        for (i in 1 until n - 1) {
            val a = m[i - 1]; val b = m[i]; val c = m[i + 1]
            if (a != null && b != null && c != null && abs(a - c) < 0.8) {
                val dd = b - a
                if (abs(abs(dd) - 12) < 0.8) m[i] = b - 12 * Math.signum(dd)
            }
        }
        // mediana su 5
        val med = Array(n) { i ->
            val win = (max(0, i - 2)..min(n - 1, i + 2)).mapNotNull { m[it] }
            if (m[i] == null || win.size < 3) m[i] else win.sorted()[win.size / 2]
        }
        // attacchi dall'inviluppo: salita netta dopo un avvallamento
        val rms = frames.map { it.rms }
        val onset = BooleanArray(n)
        for (i in 3 until n) {
            val prevMin = min(rms[i - 1], min(rms[i - 2], rms[i - 3]))
            if (rms[i] > prevMin * 1.6 && rms[i] > rms[i - 1] * 1.15 && med[i] != null) onset[i] = true
        }
        val hop = if (n > 1) frames[1].time - frames[0].time else 0.01
        // inviluppo smussato: il volume misurato oscilla di qualche punto per i battimenti delle armoniche
        val smooth = DoubleArray(n) { i -> (max(0, i - 2)..min(n - 1, i + 2)).sumOf { rms[it] } / (min(n - 1, i + 2) - max(0, i - 2) + 1) }
        val notes = mutableListOf<RawNote>()
        var curStart = -1; var vals = mutableListOf<Double>(); var lastVoiced = -1; var lastEnd = -1
        /** L'attacco vero: dove l'energia risale di più nei fotogrammi appena prima (la coda della nota
         *  precedente fa riconoscere la nuova altezza in ritardo). */
        fun attackBefore(i: Int): Int {
            var best = i; var bestRatio = 1.2
            for (k in i downTo maxOf(lastEnd + 2, i - 12, 2)) {
                val ratio = rms[k] / max(1e-9, rms[k - 2])
                if (ratio > bestRatio) { bestRatio = ratio; best = k }
            }
            return best
        }
        /** Il rilascio vero: dove il suono ha cominciato a scendere in fretta, prima di toccare la soglia. */
        fun releaseStart(i: Int): Int {
            var k = i
            while (k - 1 > curStart + 2 && smooth[k - 1] > smooth[k] * 1.025) k--
            return k
        }
        var peak = 0.0
        // dopo una nota chiusa dal rilascio, la sua coda non deve rinascere come nota nuova
        var tailOf: Int? = null
        fun close(endIdx: Int) {
            if (curStart >= 0 && vals.isNotEmpty()) {
                val st0 = frames[curStart].time - hop / 2; val en = frames[endIdx].time + hop / 2
                if (en - st0 >= st.minNoteSec) notes += RawNote(st0, en, vals.sorted()[vals.size / 2].roundToInt(), peak)
                lastEnd = endIdx
            }
            curStart = -1; vals = mutableListOf(); peak = 0.0
        }
        fun open(i: Int, v: Double) {
            val a = attackBefore(i)
            // la nota precedente finisce dove attacca questa
            if (notes.isNotEmpty() && a < i) {
                val last = notes.last()
                val at = frames[a].time - hop / 2
                if (last.end > at && at > last.start) notes[notes.size - 1] = last.copy(end = at)
            }
            curStart = a; vals.add(v); lastVoiced = i; peak = rms[i]; tailOf = null
        }
        var i = 0
        var cooldown = 0
        while (i < n) {
            val v = med[i]
            if (curStart >= 0) peak = max(peak, rms[i])
            // rilascio: il suono è sceso molto sotto il picco della nota (dito alzato o smorzato)
            if (v != null && curStart >= 0 && i - curStart >= 3 && rms[i] < peak * st.release) {
                val pitch = vals.sorted()[vals.size / 2].roundToInt()
                close(releaseStart(i)); tailOf = pitch; i++; continue
            }
            if (v == null) {
                if (curStart >= 0 && i - lastVoiced >= 3) close(lastVoiced)
                if (curStart < 0) tailOf = null
                i++; continue
            }
            if (curStart < 0) {
                val t = tailOf
                if (t != null && abs(v - t) < 0.6 && !onset[i]) { i++; continue }
                open(i, v); cooldown = 4; i++; continue
            }
            val cur = vals.sorted()[vals.size / 2].roundToInt()
            // cambio d'altezza stabile per 3 fotogrammi
            val changed = abs(v - cur) > 0.6 && (i until min(n, i + 3)).all { k -> med[k]?.let { abs(it - v) < 0.6 } == true }
            if (changed || (onset[i] && cooldown <= 0 && vals.size >= 4)) {
                close(lastVoiced)
                open(i, v); cooldown = 4; i++; continue
            }
            if (abs(v - cur) <= 0.6) vals.add(v)
            lastVoiced = i; cooldown--; i++
        }
        if (curStart >= 0) close(lastVoiced)
        return notes.filter { it.midi in st.lowestMidi..st.highestMidi }
    }

    /** Tempo dagli attacchi: autocorrelazione dell'inviluppo degli attacchi fra 60 e 180 BPM. */
    fun estimateBpm(notes: List<RawNote>): Double {
        if (notes.size < 4) return 100.0
        val res = 0.01
        val len = (notes.last().start / res).toInt() + 2
        val env = DoubleArray(len)
        notes.forEach { val k = (it.start / res).roundToInt(); for (j in -2..2) if (k + j in 0 until len) env[k + j] += 1.0 - abs(j) * 0.3 }
        var best = 100.0; var bestScore = -1.0
        var bpm = 60.0
        while (bpm <= 180.0) {
            val beat = 60.0 / bpm
            var score = 0.0
            // somma su movimento, mezzo movimento (crome) e due movimenti
            for ((mult, wgt) in listOf(1.0 to 1.0, 0.5 to 0.5, 2.0 to 0.5)) {
                val lag = (beat * mult / res).roundToInt()
                if (lag <= 0 || lag >= len) continue
                var s = 0.0
                for (k in 0 until len - lag) s += env[k] * env[k + lag]
                score += wgt * s / (len - lag)
            }
            // preferenza dolce per i tempi più comuni
            score *= 1.0 - abs(bpm - 110) / 400
            if (score > bestScore) { bestScore = score; best = bpm }
            bpm += 0.5
        }
        return best
    }

    /** Fase della griglia: lo scostamento che allinea meglio gli attacchi ai sedicesimi. */
    fun gridOffset(notes: List<RawNote>, bpm: Double): Double {
        if (notes.isEmpty()) return 0.0
        val q = 60.0 / bpm / 4
        var sx = 0.0; var sy = 0.0
        notes.forEach { val a = 2 * PI * (it.start % q) / q; sx += cos(a); sy += sin(a) }
        var ph = Math.atan2(sy, sx) / (2 * PI) * q
        if (ph < 0) ph += q
        // il primo attacco cade sul primo movimento della prima battuta
        val first = notes.first().start
        val k = Math.round((first - ph) / q)
        return ph + k * q
    }

    /** Quantizza sulla griglia dei sedicesimi e produce gli eventi (con le pause). */
    fun quantize(notes: List<RawNote>, bpm: Double, offset: Double): List<Event> {
        val q = 60.0 / bpm / 4
        data class Q(val s: Int, var e: Int, val midi: Int)
        val qs = mutableListOf<Q>()
        notes.forEach { n ->
            val s = max(0, ((n.start - offset) / q).roundToInt())
            val e = max(s + 1, ((n.end - offset) / q).roundToInt())
            if (qs.isNotEmpty() && qs.last().s == s) { // due attacchi nello stesso sedicesimo: tiene il più lungo
                if (e - s > qs.last().e - qs.last().s) qs[qs.size - 1] = Q(s, e, n.midi)
            } else qs += Q(s, e, n.midi)
        }
        for (i in 0 until qs.size - 1) {
            val a = qs[i]; val b = qs[i + 1]
            if (a.e > b.s) a.e = b.s
            // un sedicesimo di vuoto è quasi sempre arrotondamento, non una pausa scritta
            if (b.s - a.e == 1 && a.e - a.s >= 2) a.e = b.s
        }
        val events = mutableListOf<Event>()
        var t = 0
        qs.forEach { n ->
            if (n.s > t) events += Event(n.s - t, null)
            if (n.e > n.s) events += Event(n.e - n.s, Note(n.midi))
            t = max(t, n.e)
        }
        return events
    }

    /**
     * Dove comincia la battuta: lo spostamento (in sedicesimi) che mette sui tempi forti le note più
     * lunghe e più forti. Il basso tende a suonare la fondamentale sul primo movimento: è un indizio,
     * non una certezza, per questo è un'opzione e si corregge a mano.
     */
    fun downbeatShift(notes: List<RawNote>, bpm: Double, offset: Double, measureTicks: Int): Int {
        if (notes.size < 4) return 0
        val q = 60.0 / bpm / 4
        val top = notes.maxOf { it.level }.coerceAtLeast(1e-9)
        data class N(val tick: Int, val len: Int, val w: Double)
        val ns = notes.map { n ->
            val s = ((n.start - offset) / q).roundToInt()
            N(s, max(1, ((n.end - n.start) / q).roundToInt()), 0.4 + 0.6 * n.level / top)
        }
        val beat = if (measureTicks % 3 == 0 && measureTicks != 12) 4 else if (measureTicks == 12) 6 else 4
        var best = 0; var bestScore = Double.NEGATIVE_INFINITY
        for (shift in 0 until measureTicks) {
            var score = 0.0
            ns.forEach { n ->
                val pos = Math.floorMod(n.tick + shift, measureTicks)
                val w = when {
                    pos == 0 -> 3.0
                    pos % beat == 0 -> 1.2
                    pos % 2 == 0 -> 0.4
                    else -> 0.0
                }
                score += w * n.w * kotlin.math.sqrt(n.len.toDouble())
            }
            if (score > bestScore + 1e-9) { bestScore = score; best = shift }
        }
        return best
    }

    fun transcribe(mono: FloatArray, sr: Int, st: Settings = Settings(), bpmOverride: Double? = null, progress: (Float) -> Unit = {}): Result {
        val x = resample(mono, sr)
        val frames = analyze(x, st, progress)
        val notes = segment(frames, st)
        val bpm = bpmOverride ?: estimateBpm(notes)
        val off = gridOffset(notes, bpm)
        return Result(frames, notes, bpm, off)
    }
}

/** FFT radix-2 in place. */
object Fft {
    fun transform(re: DoubleArray, im: DoubleArray, inverse: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = 2 * PI / len * if (inverse) 1 else -1
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
        if (inverse) for (i in 0 until n) { re[i] /= n; im[i] /= n }
    }
}
