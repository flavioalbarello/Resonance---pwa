package app.bassstudio.core

/**
 * Dalla linea continua di eventi alle battute: ogni evento si spezza alle stanghette e in figure
 * scrivibili, legate fra loro. eventIndex = -1 per le pause di riempimento dell'ultima battuta.
 */
data class Piece(
    val eventIndex: Int,
    val start: Int,
    val dur: Int,
    val note: Note?,
    val tieFromPrev: Boolean,
    val tieToNext: Boolean,
)

data class MeasureLayout(val index: Int, val start: Int, val pieces: List<Piece>)

object MeasureLayouter {
    fun layout(song: Song): List<MeasureLayout> {
        val mt = song.measureTicks
        val pieces = mutableListOf<Piece>()
        var t = 0
        song.events.forEachIndexed { i, e ->
            val parts = split(t, e.dur, mt, song.beamGroupTicks)
            parts.forEachIndexed { k, (s, d) ->
                pieces += Piece(i, s, d, e.note,
                    tieFromPrev = e.note != null && k > 0,
                    tieToNext = e.note != null && k < parts.size - 1)
            }
            t += e.dur
        }
        val total = maxOf(t, 1)
        val measures = (total + mt - 1) / mt
        // pause di riempimento per completare l'ultima battuta
        val end = measures * mt
        if (t < end) split(t, end - t, mt, song.beamGroupTicks).forEach { (s, d) -> pieces += Piece(-1, s, d, null, false, false) }
        val out = (0 until measures).map { m -> MeasureLayout(m, m * mt, pieces.filter { it.start / mt == m }) }
        return out
    }

    /** Spezza [start, start+dur) in figure scrivibili, senza attraversare stanghette. */
    fun split(start: Int, dur: Int, measureTicks: Int, beatTicks: Int): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        var p = start; var left = dur
        while (left > 0) {
            val inMeasure = p % measureTicks
            val room = minOf(left, measureTicks - inMeasure)
            var v = Durations.WRITABLE.firstOrNull { it <= room && aligned(inMeasure, it, beatTicks, measureTicks) } ?: 1
            if (v > room) v = room
            out += p to v
            p += v; left -= v
        }
        return out
    }

    private fun aligned(pos: Int, v: Int, beat: Int, measure: Int): Boolean {
        if (v > measure) return false
        val b = Durations.base(v)
        return pos % minOf(b, beat) == 0
    }

    /** Gruppi da unire con la travatura: crome e semicrome dentro lo stesso movimento. */
    fun beamGroups(m: MeasureLayout, groupTicks: Int): List<List<Int>> {
        val groups = mutableListOf<List<Int>>()
        var cur = mutableListOf<Int>()
        var curBeat = -1
        m.pieces.forEachIndexed { i, p ->
            val beat = (p.start - m.start) / groupTicks
            val beamable = p.note != null && p.dur < 4
            if (!beamable || beat != curBeat) {
                if (cur.size >= 2) groups += cur
                cur = mutableListOf()
            }
            if (beamable) { cur += i; curBeat = beat } else curBeat = -1
        }
        if (cur.size >= 2) groups += cur
        return groups
    }
}
