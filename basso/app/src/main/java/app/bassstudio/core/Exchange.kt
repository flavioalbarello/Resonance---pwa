package app.bassstudio.core

import kotlin.math.max
import kotlin.math.roundToInt

/** Tablature di testo (quelle dei siti) in entrata e in uscita. */
object AsciiTab {
    private val lineRx = Regex("""^\s*([A-Ga-g][#b]?)?\s*[|:]?([-0-9|xhpsb/\\~^().*rtgv ]*-[-0-9|xhpsb/\\~^().*rtgv ]*)\|?\s*$""")

    data class Parsed(val song: Song, val warnings: List<String>)

    fun parse(text: String, title: String = "Tab importata", bpm: Int = 100, beats: Int = 4): Parsed {
        val warnings = mutableListOf<String>()
        val blocks = mutableListOf<List<Pair<String?, String>>>()
        var cur = mutableListOf<Pair<String?, String>>()
        for (raw in text.lines()) {
            val m = lineRx.matchEntire(raw.trimEnd())
            if (m != null && raw.count { it == '-' } >= 3) {
                val name = m.groupValues[1].ifEmpty { null }
                val body = raw.substring(raw.indexOfFirst { it == '|' || it == '-' }.coerceAtLeast(0))
                cur.add(name to body)
            } else {
                if (cur.size >= 4) blocks += cur
                cur = mutableListOf()
            }
        }
        if (cur.size >= 4) blocks += cur
        require(blocks.isNotEmpty()) { "Nessuna tablatura riconosciuta: servono da 4 a 7 righe con trattini (es. G|--3--|)." }
        val nStrings = blocks.groupingBy { it.size }.eachCount().maxBy { it.value }.key.coerceIn(4, 7)
        val names = blocks.first { it.size == nStrings }.map { it.first }
        val tuning = guessTuning(nStrings, names)
        if (blocks.any { it.size != nStrings }) warnings += "Blocchi con un numero di corde diverso: ignorati."
        val song0 = Song(id = "", title = title, tuning = tuning, bpm = bpm, beats = beats, events = emptyList())
        val mt = song0.measureTicks
        val events = mutableListOf<Event>()
        var pendingRest = 0
        for (b in blocks.filter { it.size == nStrings }) {
            val lines = b.map { it.second }
            val width = lines.maxOf { it.length }
            val padded = lines.map { it.padEnd(width, '-') }
            // stanghette: colonne dove tutte le righe hanno '|'
            val bars = (0 until width).filter { c -> padded.all { it[c] == '|' } }
            val cuts = (listOf(-1) + bars + listOf(width)).distinct().sorted()
            for (k in 0 until cuts.size - 1) {
                val a = cuts[k] + 1; val z = cuts[k + 1]
                val w = z - a
                if (w < 2) continue
                // attacchi in questa battuta
                val onsets = mutableListOf<Pair<Int, Pair<Int, Int>>>() // colonna → (corda, tasto)
                var c = a
                while (c < z) {
                    var found: Pair<Int, Int>? = null; var span = 1
                    for (row in padded.indices) {
                        val ch = padded[row][c]
                        if (ch.isDigit() && (c == a || !padded[row][c - 1].isDigit())) {
                            var e = c; while (e < z && padded[row][e].isDigit()) e++
                            val fret = padded[row].substring(c, e).toInt()
                            val string = nStrings - 1 - row
                            if (found == null || string < found.first) { found = string to fret; span = e - c }
                        }
                    }
                    if (found != null) onsets += c to found
                    c += span
                }
                val ticks = onsets.map { (col, _) -> (((col - a).toDouble() / w) * mt).roundToInt().coerceIn(0, mt - 1) }
                if (onsets.isEmpty()) { pendingRest += mt; continue }
                if (ticks[0] > 0) pendingRest += ticks[0]
                if (pendingRest > 0) { events += Event(pendingRest, null); pendingRest = 0 }
                onsets.forEachIndexed { i, (_, sf) ->
                    val start = ticks[i]
                    val end = if (i + 1 < ticks.size) ticks[i + 1] else mt
                    if (end <= start) return@forEachIndexed
                    val (s, f) = sf
                    events += Event(end - start, Note(tuning[s] + f, s, f, fixed = true))
                }
            }
        }
        if (events.isEmpty()) warnings += "Nessuna nota trovata."
        warnings += "Il ritmo è ricavato dalla distanza fra i numeri: controllalo."
        return Parsed(song0.copy(events = events), warnings)
    }

    private fun guessTuning(n: Int, names: List<String?>): List<Int> {
        val letters = names.reversed().map { it?.uppercase() }
        if (letters.all { it != null }) {
            Tunings.presets[n]?.forEach { p ->
                val pl = p.strings.map { Pitch.name(it, 0, italian = false, withOctave = false).replace("♯", "#").uppercase() }
                if (pl == letters.map { it!!.replace("B#", "C") }) return p.strings
            }
        }
        return Tunings.standard(n).strings
    }

    fun export(song: Song, measuresPerLine: Int = 4): String {
        val n = song.tuning.size
        val measures = MeasureLayouter.layout(song)
        val sb = StringBuilder()
        sb.append(song.title).append("\n")
        sb.append("Accordatura: ").append(Tunings.describe(song.tuning, italian = false)).append(" · ").append(song.bpm).append(" BPM · ")
            .append(song.beats).append('/').append(song.beatUnit).append("\n\n")
        val labels = (0 until n).map { s -> Pitch.name(song.tuning[s], 0, italian = false, withOctave = false).replace("♯", "#").padEnd(2) }
        measures.chunked(measuresPerLine).forEach { chunk ->
            val rows = Array(n) { StringBuilder(labels[it] + "|") }
            chunk.forEach { m ->
                m.pieces.forEach { p ->
                    val cell = max(3, p.dur * 2)
                    for (s in 0 until n) {
                        val txt = if (p.note != null && p.note.placed && p.note.string == s && !p.tieFromPrev) p.note.fret.toString() else ""
                        rows[s].append("-").append(txt).append("-".repeat(cell - 1 - txt.length))
                    }
                }
                for (s in 0 until n) rows[s].append("-|")
            }
            for (s in n - 1 downTo 0) sb.append(rows[s]).append('\n')
            sb.append('\n')
        }
        return sb.toString()
    }
}

/** MusicXML: si apre in MuseScore, Guitar Pro, Sibelius, con pentagramma e tab. */
object MusicXml {
    fun export(song: Song): String {
        val measures = MeasureLayouter.layout(song)
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="no"?>
<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" "http://www.musicxml.org/dtds/partwise.dtd">
<score-partwise version="4.0">
  <work><work-title>${esc(song.title)}</work-title></work>
  <part-list><score-part id="P1"><part-name>Basso elettrico</part-name></score-part></part-list>
  <part id="P1">
""")
        val n = song.tuning.size
        measures.forEach { m ->
            sb.append("    <measure number=\"${m.index + 1}\">\n")
            if (m.index == 0) {
                sb.append("""      <attributes>
        <divisions>4</divisions>
        <key><fifths>${song.keyFifths}</fifths></key>
        <time><beats>${song.beats}</beats><beat-type>${song.beatUnit}</beat-type></time>
        <clef><sign>F</sign><line>4</line></clef>
        <staff-details><staff-lines>5</staff-lines></staff-details>
        <transpose><diatonic>0</diatonic><chromatic>0</chromatic><octave-change>-1</octave-change></transpose>
      </attributes>
      <direction placement="above"><direction-type><metronome><beat-unit>quarter</beat-unit><per-minute>${song.bpm}</per-minute></metronome></direction-type><sound tempo="${song.bpm}"/></direction>
""")
                // l'accordatura come commento leggibile
                sb.append("      <!-- accordatura: ${Tunings.describe(song.tuning, italian = false)} -->\n")
            }
            m.pieces.forEach { p ->
                sb.append("      <note>\n")
                if (p.note == null) sb.append("        <rest/>\n") else {
                    val s = Speller.spell(p.note.midi + 12, song.keyFifths)
                    sb.append("        <pitch><step>${"CDEFGAB"[s.step]}</step>${if (s.alter != 0) "<alter>${s.alter}</alter>" else ""}<octave>${s.octave}</octave></pitch>\n")
                }
                sb.append("        <duration>${p.dur}</duration>\n")
                if (p.tieFromPrev) sb.append("        <tie type=\"stop\"/>\n")
                if (p.tieToNext) sb.append("        <tie type=\"start\"/>\n")
                sb.append("        <type>${type(Durations.base(p.dur))}</type>\n")
                if (Durations.isDotted(p.dur)) sb.append("        <dot/>\n")
                val tech = p.note?.takeIf { it.placed }?.let { "<technical><string>${n - it.string}</string><fret>${it.fret}</fret></technical>" } ?: ""
                val ties = (if (p.tieFromPrev) "<tied type=\"stop\"/>" else "") + (if (p.tieToNext) "<tied type=\"start\"/>" else "")
                if (tech.isNotEmpty() || ties.isNotEmpty()) sb.append("        <notations>$ties$tech</notations>\n")
                sb.append("      </note>\n")
            }
            sb.append("    </measure>\n")
        }
        sb.append("  </part>\n</score-partwise>\n")
        return sb.toString()
    }

    private fun type(b: Int) = when (b) { 16 -> "whole"; 8 -> "half"; 4 -> "quarter"; 2 -> "eighth"; else -> "16th" }
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
