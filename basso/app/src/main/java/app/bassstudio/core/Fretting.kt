package app.bassstudio.core

import kotlin.math.abs

/**
 * Spartito → tablatura. Ogni altezza si può suonare in più punti della tastiera: si sceglie la
 * sequenza che fa muovere meno la mano (Viterbi sulle posizioni possibili).
 */
object Fretting {
    data class Pos(val string: Int, val fret: Int)

    fun positions(midi: Int, tuning: List<Int>, maxFret: Int): List<Pos> =
        tuning.indices.mapNotNull { s -> val f = midi - tuning[s]; if (f in 0..maxFret) Pos(s, f) else null }

    /** Preferenze dell'utente sulla diteggiatura. */
    data class Style(val preferLow: Boolean = true, val avoidOpen: Boolean = false, val handSpan: Int = 4)

    private fun stateCost(p: Pos, st: Style): Double {
        var c = 0.0
        if (p.fret > 12) c += (p.fret - 12) * 0.25
        if (st.preferLow) c += p.fret * 0.02
        if (p.fret == 0 && st.avoidOpen) c += 1.5
        return c
    }

    private fun transition(a: Pos, b: Pos, st: Style): Double {
        val strings = abs(a.string - b.string) * 0.35
        if (b.fret == 0 || a.fret == 0) return strings + 0.3 // la corda vuota libera la mano
        val d = abs(a.fret - b.fret)
        val stretch = if (d <= st.handSpan - 1) d * 0.3 else (st.handSpan - 1) * 0.3 + (d - st.handSpan + 1) * 1.2
        return strings + stretch
    }

    /**
     * Assegna corda e tasto a tutte le note. Le note "fixed" (scelte a mano nella tab) restano dove
     * sono e fanno da ancora; con keepFixed=false si ricalcola tutto.
     */
    fun assign(song: Song, style: Style = Style(), keepFixed: Boolean = true): Song {
        val idx = song.events.indices.filter { song.events[it].note != null }
        if (idx.isEmpty()) return song
        val cands = idx.map { i ->
            val n = song.events[i].note!!
            if (keepFixed && n.fixed && n.placed && song.tuning.getOrNull(n.string)?.let { it + n.fret == n.midi } == true)
                listOf(Pos(n.string, n.fret))
            else positions(n.midi, song.tuning, song.maxFret)
        }
        val chosen = viterbi(cands, style)
        val events = song.events.toMutableList()
        idx.forEachIndexed { k, i ->
            val n = events[i].note!!
            val p = chosen[k]
            events[i] = events[i].copy(note = if (p == null) n.copy(string = -1, fret = -1, fixed = false)
                else n.copy(string = p.string, fret = p.fret, fixed = keepFixed && n.fixed))
        }
        return song.copy(events = events)
    }

    /** Le note senza posizioni possibili (fuori estensione) spezzano la catena. */
    private fun viterbi(cands: List<List<Pos>>, st: Style): List<Pos?> {
        val out = arrayOfNulls<Pos>(cands.size)
        var start = 0
        while (start < cands.size) {
            if (cands[start].isEmpty()) { start++; continue }
            var end = start
            while (end + 1 < cands.size && cands[end + 1].isNotEmpty()) end++
            val n = end - start + 1
            val cost = Array(n) { DoubleArray(cands[start + it].size) }
            val back = Array(n) { IntArray(cands[start + it].size) }
            cands[start].forEachIndexed { j, p -> cost[0][j] = stateCost(p, st) }
            for (k in 1 until n) {
                val cur = cands[start + k]; val prev = cands[start + k - 1]
                cur.forEachIndexed { j, p ->
                    var best = Double.MAX_VALUE; var arg = 0
                    prev.forEachIndexed { i, q ->
                        val c = cost[k - 1][i] + transition(q, p, st)
                        if (c < best) { best = c; arg = i }
                    }
                    cost[k][j] = best + stateCost(p, st); back[k][j] = arg
                }
            }
            var j = cost[n - 1].indices.minBy { cost[n - 1][it] }
            for (k in n - 1 downTo 0) {
                out[start + k] = cands[start + k][j]
                if (k > 0) j = back[k][j]
            }
            start = end + 1
        }
        return out.toList()
    }

    /** Sposta una nota sulla corda vicina mantenendo l'altezza. */
    fun moveString(note: Note, tuning: List<Int>, maxFret: Int, dir: Int): Note? {
        var s = note.string + dir
        while (s in tuning.indices) {
            val f = note.midi - tuning[s]
            if (f in 0..maxFret) return note.copy(string = s, fret = f, fixed = true)
            s += dir
        }
        return null
    }

    /** Cambia accordatura. keepPitches: le note restano, la tab si ricalcola; altrimenti restano i tasti. */
    fun retune(song: Song, newTuning: List<Int>, keepPitches: Boolean): Song {
        if (keepPitches) {
            val cleared = song.copy(tuning = newTuning, events = song.events.map { e ->
                e.copy(note = e.note?.copy(string = -1, fret = -1, fixed = false))
            })
            return assign(cleared, keepFixed = false)
        }
        val events = song.events.map { e ->
            val n = e.note ?: return@map e
            if (!n.placed) return@map e
            // stessa corda contata dall'alto, così 4→5 corde aggiunge il Si grave
            val fromTop = song.tuning.size - 1 - n.string
            val s = newTuning.size - 1 - fromTop
            if (s !in newTuning.indices) e.copy(note = n.copy(string = -1, fret = -1, fixed = false))
            else e.copy(note = n.copy(string = s, midi = newTuning[s] + n.fret))
        }
        return song.copy(tuning = newTuning, events = events)
    }

    fun transpose(song: Song, semitones: Int): Song {
        val moved = song.copy(events = song.events.map { e ->
            e.copy(note = e.note?.let { it.copy(midi = it.midi + semitones, fixed = false) })
        })
        return assign(moved, keepFixed = false)
    }
}
