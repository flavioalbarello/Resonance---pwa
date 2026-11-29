package app.bassstudio.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** Ruoli di colore: chi disegna decide i colori veri (tema chiaro/scuro). */
enum class Role { INK, MUTED, SELECT, PLAY, ERROR, BG, ACCENT }

sealed interface Prim
data class PLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val w: Float, val role: Role = Role.INK) : Prim
data class PRect(val x: Float, val y: Float, val w: Float, val h: Float, val role: Role) : Prim
data class PGlyph(val x: Float, val y: Float, val glyph: Char, val size: Float, val role: Role = Role.INK) : Prim
/** Testo: (x, y) è il centro se center, altrimenti l'inizio; y è la linea di base. */
data class PText(val x: Float, val y: Float, val text: String, val size: Float, val role: Role = Role.INK, val center: Boolean = true, val bold: Boolean = false) : Prim
data class PBeam(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val thick: Float, val role: Role = Role.INK) : Prim
/** Legatura di valore: arco da (x1,y) a (x2,y), concavo verso il basso se up. */
data class PTie(val x1: Float, val x2: Float, val y: Float, val up: Boolean, val sp: Float, val role: Role = Role.INK) : Prim

/** Codici SMuFL (font Bravura). */
object Smufl {
    const val F_CLEF = ''
    const val HEAD_WHOLE = ''
    const val HEAD_HALF = ''
    const val HEAD_BLACK = ''
    const val FLAG8_UP = ''
    const val FLAG8_DOWN = ''
    const val FLAG16_UP = ''
    const val FLAG16_DOWN = ''
    const val REST_WHOLE = ''
    const val REST_HALF = ''
    const val REST_QUARTER = ''
    const val REST_8 = ''
    const val REST_16 = ''
    const val FLAT = ''
    const val NATURAL = ''
    const val SHARP = ''
    const val DOT = ''
    fun timeDigit(d: Int) = (''.code + d).toChar()
}

data class EngraveOptions(
    val width: Float,
    val sp: Float,
    val showStaff: Boolean = true,
    val showTab: Boolean = true,
    val selected: Int = -1,
    val selString: Int = -1,
    val playing: Int = -1,
    val italian: Boolean = true,
    val editing: Boolean = true,
)

data class SystemGeom(val top: Float, val bottom: Float, val staffTop: Float, val tabTop: Float, val ts: Float)
data class Hit(val eventIndex: Int, val x0: Float, val x1: Float, val system: Int)
data class HitResult(val eventIndex: Int, val string: Int?, val staffDiatonic: Int?)

class Engraving(val prims: List<Prim>, val width: Float, val height: Float, val hits: List<Hit>, val systems: List<SystemGeom>,
                private val tuningSize: Int, private val opt: EngraveOptions, val cursorY: Float) {
    /** Dal tocco all'evento (e alla corda o al gradino del pentagramma). */
    fun hit(x: Float, y: Float): HitResult? {
        val si = systems.indexOfFirst { y >= it.top && y < it.bottom }.takeIf { it >= 0 } ?: return null
        val g = systems[si]
        val h = hits.filter { it.system == si }.minByOrNull {
            if (x < it.x0) it.x0 - x else if (x > it.x1) x - it.x1 else 0f
        } ?: return null
        var string: Int? = null; var dia: Int? = null
        val sp = opt.sp
        if (opt.showTab && y >= g.tabTop - g.ts) {
            val k = ((y - g.tabTop) / g.ts + 0.5f).toInt().coerceIn(0, tuningSize - 1)
            string = tuningSize - 1 - k
        } else if (opt.showStaff) {
            val bottomLine = g.staffTop + 4 * sp
            val pos = Math.round((bottomLine - y) / (sp / 2))
            dia = pos + 18 - 7 // da scritto a reale: un'ottava sotto
        }
        return HitResult(h.eventIndex, string, dia)
    }
}

/**
 * Impagina pentagramma (chiave di Fa, il basso suona un'ottava sotto lo scritto) e tablatura,
 * a capo per righe. Produce primitive pure: le disegna Compose sul telefono e SvgWriter nelle prove.
 */
object Engraver {
    private const val WRITTEN_OFFSET = 12
    private const val G2_DIATONIC = 18 // riga in basso della chiave di Fa

    private class PieceInfo(
        val p: Piece, val pos: Int?, val acc: Int?, var x: Float = 0f, var w: Float = 0f,
    )

    private class MeasureInfo(val m: MeasureLayout, val pieces: List<PieceInfo>, val width: Float)

    fun engrave(song: Song, o: EngraveOptions): Engraving {
        val sp = o.sp
        val ts = sp * 1.6f
        val n = song.tuning.size
        val prims = mutableListOf<Prim>()
        val hits = mutableListOf<Hit>()
        val systems = mutableListOf<SystemGeom>()
        val measures = layoutWithCursor(song, o.editing)
        val keyAlters = Speller.keyAlters(song.keyFifths)

        val infos = measures.map { m ->
            val running = HashMap<Int, Int>()
            val ps = m.pieces.map { p ->
                var pos: Int? = null; var acc: Int? = null
                if (p.note != null) {
                    val s = Speller.spell(p.note.midi + WRITTEN_OFFSET, song.keyFifths)
                    pos = s.diatonic - G2_DIATONIC
                    val cur = running[s.diatonic] ?: keyAlters[s.step]
                    if (s.alter != cur && !p.tieFromPrev) acc = s.alter
                    running[s.diatonic] = s.alter
                }
                val info = PieceInfo(p, pos, acc)
                var w = sp * (2.1f + 1.0f * (ln(Durations.base(p.dur).toFloat()) / ln(2f)))
                if (Durations.isDotted(p.dur)) w += sp * 0.7f
                if (acc != null) w += sp * 1.2f
                if (o.showTab && (p.note?.fret ?: 0) >= 10) w = max(w, sp * 2.8f)
                info.w = w
                info
            }
            MeasureInfo(m, ps, ps.sumOf { it.w.toDouble() }.toFloat() + sp * 1.6f)
        }

        val keyCount = abs(song.keyFifths)
        val headerStaff = if (o.showStaff) sp * (3.6f + keyCount * 1.05f) else 0f
        val headerTab = if (o.showTab) sp * 2.8f else 0f
        val header = max(headerStaff, headerTab) + sp * 0.6f
        val timeW = sp * 2.6f
        val left = sp * (if (o.showTab) 2.6f else 1.0f)
        val right = o.width - sp * 0.8f

        // righe
        val lines = mutableListOf<MutableList<MeasureInfo>>()
        var avail = 0f
        infos.forEachIndexed { i, mi ->
            val first = i == 0
            if (lines.isEmpty() || avail < mi.width) {
                lines += mutableListOf<MeasureInfo>()
                avail = right - left - header - if (first) timeW else 0f
            }
            lines.last() += mi
            avail -= mi.width
        }

        var y = sp * 1.5f
        lines.forEachIndexed { li, line ->
            // estensione verticale della riga
            val posList = line.flatMap { it.pieces }.mapNotNull { it.pos }
            val maxPos = posList.maxOrNull() ?: 4
            val minPos = posList.minOrNull() ?: 4
            val topPad = max(2.8f, (maxPos - 8) / 2f + 1.8f + if (maxPos < 4) 0f else 0f) * sp
            val botPad = max(3.0f, (-minPos) / 2f + 1.8f) * sp
            val sysTop = y
            val staffTop = if (o.showStaff) y + topPad else y
            val staffBottom = staffTop + 4 * sp
            val tabTop = if (o.showTab) (if (o.showStaff) staffBottom + botPad + sp * 0.8f else y + sp * 1.6f) else staffBottom
            val tabBottom = tabTop + (n - 1) * ts
            val sysBottom = (if (o.showTab) tabBottom + (if (o.showStaff) sp * 1.6f else sp * 4.2f) else staffBottom + botPad)
            systems += SystemGeom(sysTop, sysBottom, staffTop, tabTop, ts)
            val firstMeasure = line.first().m.index

            // giustificazione
            val natural = line.sumOf { it.width.toDouble() }.toFloat()
            val room = right - left - header - (if (li == 0) timeW else 0f)
            val isLast = li == lines.size - 1
            val stretch = if (isLast && natural < room * 0.75f) 1f else room / natural

            // linee
            val lineEnd = if (stretch == 1f) left + header + (if (li == 0) timeW else 0f) + natural else right
            if (o.showStaff) for (k in 0..4) prims += PLine(left, staffTop + k * sp, lineEnd, staffTop + k * sp, sp * 0.11f)
            if (o.showTab) for (k in 0 until n) prims += PLine(left, tabTop + k * ts, lineEnd, tabTop + k * ts, sp * 0.1f, Role.MUTED)

            // intestazione
            prims += PText(sp * 0.4f, sysTop + sp * 0.2f, (firstMeasure + 1).toString(), sp * 1.1f, Role.MUTED, center = false)
            if (o.showStaff) {
                prims += PGlyph(left + sp * 0.4f, staffTop + sp, Smufl.F_CLEF, sp * 4)
                val sharpPos = intArrayOf(6, 3, 7, 4, 1, 5, 2)
                val flatPos = intArrayOf(2, 5, 1, 4, 0, 3, -1)
                for (k in 0 until keyCount) {
                    val pos = if (song.keyFifths > 0) sharpPos[k] else flatPos[k]
                    prims += PGlyph(left + sp * (3.2f + k * 1.05f), staffTop + 4 * sp - pos * sp / 2, if (song.keyFifths > 0) Smufl.SHARP else Smufl.FLAT, sp * 4)
                }
            }
            if (o.showTab) {
                val mid = (tabTop + tabBottom) / 2
                val ls = min(ts * 0.85f, sp * 1.3f)
                listOf("T", "A", "B").forEachIndexed { k, c ->
                    prims += PText(left + sp * 1.3f, mid + (k - 1) * ls * 1.05f + ls * 0.35f, c, ls, Role.INK, bold = true)
                }
                for (s in 0 until n) {
                    val yy = tabTop + (n - 1 - s) * ts
                    prims += PText(sp * 1.2f, yy + ts * 0.25f, Pitch.name(song.tuning[s], 0, o.italian, withOctave = false), ts * 0.62f, Role.MUTED)
                }
            }
            var x = left + header
            if (li == 0) {
                if (o.showStaff) {
                    numberGlyphs(prims, x + sp * 1.0f, staffTop + sp, song.beats, sp)
                    numberGlyphs(prims, x + sp * 1.0f, staffTop + 3 * sp, song.beatUnit, sp)
                }
                x += timeW
            }
            // stanghetta iniziale
            if (o.showStaff) prims += PLine(left, staffTop, left, staffBottom, sp * 0.12f)
            if (o.showTab) prims += PLine(left, tabTop, left, tabBottom, sp * 0.12f, Role.MUTED)

            line.forEachIndexed { mIdx, mi ->
                var px = x + sp * 1.1f * stretch
                mi.pieces.forEach { pi -> pi.x = px; px += pi.w * stretch }
                val mEnd = x + mi.width * stretch
                // selezione e riproduzione (sotto l'inchiostro)
                mi.pieces.forEach { pi ->
                    val ei = pi.p.eventIndex
                    val isCursor = ei == -2
                    val sel = (ei >= 0 && ei == o.selected) || (isCursor && o.selected == song.events.size)
                    val x0 = pi.x - sp * 0.6f; val w = pi.w * stretch
                    if (ei >= 0 || isCursor) hits += Hit(if (isCursor) song.events.size else ei, x0, x0 + w, li)
                    if (sel) {
                        prims += PRect(x0, sysTop, w, sysBottom - sysTop, Role.SELECT)
                        if (o.showTab && o.selString in 0 until n) {
                            val yy = tabTop + (n - 1 - o.selString) * ts
                            prims += PRect(x0, yy - ts * 0.5f, w, ts, Role.SELECT)
                        }
                    }
                    if (ei >= 0 && ei == o.playing) prims += PRect(x0, sysTop, w, sysBottom - sysTop, Role.PLAY)
                }
                if (o.showStaff) drawStaffMeasure(prims, mi, staffTop, sp, song.beamGroupTicks)
                if (o.showTab) drawTabMeasure(prims, mi, tabTop, ts, sp, n, song, o.showStaff)
                val isFinal = li == lines.size - 1 && mIdx == line.size - 1
                if (o.showStaff) barline(prims, mEnd, staffTop, staffBottom, sp, isFinal && !o.editing, Role.INK)
                if (o.showTab) barline(prims, mEnd, tabTop, tabBottom, sp, isFinal && !o.editing, Role.MUTED)
                x = mEnd
            }
            y = sysBottom + sp * 1.4f
        }
        val cursorY = systems.getOrNull(hits.firstOrNull { it.eventIndex == o.selected }?.system ?: -1)?.top ?: 0f
        return Engraving(prims, o.width, y, hits, systems, n, o, cursorY)
    }

    /** In modifica c'è sempre una casella vuota dopo l'ultima nota: è lì che si scrive. */
    private fun layoutWithCursor(song: Song, editing: Boolean): List<MeasureLayout> {
        val ms = MeasureLayouter.layout(song)
        if (!editing) return ms
        val total = song.totalTicks
        val mt = song.measureTicks
        val result = ms.toMutableList()
        if (total > 0 && total % mt == 0) {
            val parts = MeasureLayouter.split(total, mt, mt, song.beamGroupTicks).map { (s, d) -> Piece(-1, s, d, null, false, false) }
            result += MeasureLayout(ms.size, total, parts)
        }
        // la prima pausa di riempimento diventa il cursore di inserimento
        return result.map { m ->
            m.copy(pieces = m.pieces.map { if (it.eventIndex == -1 && it.start == total) it.copy(eventIndex = -2) else it })
        }
    }

    private fun numberGlyphs(prims: MutableList<Prim>, cx: Float, y: Float, v: Int, sp: Float) {
        val s = v.toString()
        val w = sp * 1.8f
        s.forEachIndexed { i, c -> prims += PGlyph(cx + (i - (s.length - 1) / 2f) * w - sp * 0.9f, y, Smufl.timeDigit(c - '0'), sp * 4) }
    }

    private fun barline(prims: MutableList<Prim>, x: Float, top: Float, bottom: Float, sp: Float, final: Boolean, role: Role) {
        if (final) {
            prims += PLine(x - sp * 0.7f, top, x - sp * 0.7f, bottom, sp * 0.14f, role)
            prims += PLine(x - sp * 0.2f, top, x - sp * 0.2f, bottom, sp * 0.5f, role)
        } else prims += PLine(x, top, x, bottom, sp * 0.13f, role)
    }

    private fun yOf(pos: Int, staffTop: Float, sp: Float) = staffTop + 4 * sp - pos * sp / 2

    private fun drawStaffMeasure(prims: MutableList<Prim>, mi: MeasureInfo, staffTop: Float, sp: Float, groupTicks: Int) {
        val fs = sp * 4
        val headW = sp * 1.18f
        val groups = MeasureLayouter.beamGroups(mi.m, groupTicks)
        val inGroup = HashMap<Int, Int>()
        groups.forEachIndexed { g, idx -> idx.forEach { inGroup[it] = g } }
        val stemTips = HashMap<Int, Float>()
        val stemUp = HashMap<Int, Boolean>()

        // direzione e punte delle travature
        groups.forEach { idx ->
            val ps = idx.map { mi.pieces[it] }
            val up = ps.map { it.pos!! }.average() < 4
            val xs = ps.map { if (up) it.x + headW - sp * 0.06f else it.x + sp * 0.06f }
            val ys = ps.map { yOf(it.pos!!, staffTop, sp) }
            val tip0 = if (up) ys.first() - 3.5f * sp else ys.first() + 3.5f * sp
            val tip1 = if (up) ys.last() - 3.5f * sp else ys.last() + 3.5f * sp
            var slope = if (xs.last() > xs.first()) (tip1 - tip0) / (xs.last() - xs.first()) else 0f
            val maxRise = sp * 1.0f / max(1f, xs.last() - xs.first())
            slope = slope.coerceIn(-maxRise, maxRise)
            var b = tip0
            ps.indices.forEach { k ->
                val beamY = b + slope * (xs[k] - xs.first())
                if (up && beamY > ys[k] - 3.0f * sp) b -= beamY - (ys[k] - 3.0f * sp)
                if (!up && beamY < ys[k] + 3.0f * sp) b += (ys[k] + 3.0f * sp) - beamY
            }
            idx.forEachIndexed { k, pIdx -> stemTips[pIdx] = b + slope * (xs[k] - xs.first()); stemUp[pIdx] = up }
            val th = sp * 0.5f
            val sign = if (up) 1f else -1f
            // travatura principale
            prims += PBeam(xs.first(), b, xs.last(), b + slope * (xs.last() - xs.first()), th)
            // seconda travatura per le semicrome
            val y2 = { xx: Float -> b + slope * (xx - xs.first()) + sign * sp * 0.75f }
            ps.indices.forEach { k ->
                if (Durations.base(ps[k].p.dur) != 1) return@forEach
                val nextIs16 = k + 1 < ps.size && Durations.base(ps[k + 1].p.dur) == 1
                val prevIs16 = k > 0 && Durations.base(ps[k - 1].p.dur) == 1
                if (nextIs16) prims += PBeam(xs[k], y2(xs[k]), xs[k + 1], y2(xs[k + 1]), th)
                else if (!prevIs16) {
                    val x2 = if (k > 0) xs[k] - sp * 1.1f else xs[k] + sp * 1.1f
                    prims += PBeam(min(xs[k], x2), y2(min(xs[k], x2)), max(xs[k], x2), y2(max(xs[k], x2)), th)
                }
            }
        }

        mi.pieces.forEachIndexed { i, pi ->
            val p = pi.p
            val base = Durations.base(p.dur)
            if (p.note == null) {
                val (g, pos) = when (base) {
                    16 -> Smufl.REST_WHOLE to 6; 8 -> Smufl.REST_HALF to 4; 4 -> Smufl.REST_QUARTER to 4
                    2 -> Smufl.REST_8 to 4; else -> Smufl.REST_16 to 4
                }
                val role = if (p.eventIndex < 0) Role.MUTED else Role.INK
                val rx = if (base == 16 && mi.pieces.size == 1) pi.x + sp * 0.5f else pi.x
                prims += PGlyph(rx, yOf(pos, staffTop, sp), g, fs, role)
                if (Durations.isDotted(p.dur)) prims += PGlyph(rx + sp * 1.6f, yOf(5, staffTop, sp), Smufl.DOT, fs, role)
                return@forEachIndexed
            }
            val pos = pi.pos!!
            val y = yOf(pos, staffTop, sp)
            val outOfRange = !p.note.placed
            val role = if (outOfRange) Role.ERROR else Role.INK
            // tagli addizionali
            val lw = sp * 0.16f
            if (pos <= -2) { var lp = -2; while (lp >= pos) { val ly = yOf(lp, staffTop, sp); prims += PLine(pi.x - sp * 0.4f, ly, pi.x + headW + sp * 0.4f, ly, lw); lp -= 2 } }
            if (pos >= 10) { var lp = 10; while (lp <= pos) { val ly = yOf(lp, staffTop, sp); prims += PLine(pi.x - sp * 0.4f, ly, pi.x + headW + sp * 0.4f, ly, lw); lp += 2 } }
            // alterazione
            pi.acc?.let { a ->
                val g = when (a) { 1 -> Smufl.SHARP; -1 -> Smufl.FLAT; else -> Smufl.NATURAL }
                prims += PGlyph(pi.x - sp * 1.25f, y, g, fs, role)
            }
            val head = when (base) { 16 -> Smufl.HEAD_WHOLE; 8 -> Smufl.HEAD_HALF; else -> Smufl.HEAD_BLACK }
            prims += PGlyph(pi.x, y, head, fs, role)
            if (Durations.isDotted(p.dur)) {
                val dy = if (pos % 2 == 0) yOf(pos + 1, staffTop, sp) else y
                prims += PGlyph(pi.x + headW + sp * 0.35f, dy, Smufl.DOT, fs, role)
            }
            // gambo
            if (base < 16) {
                val up = stemUp[i] ?: (pos < 4)
                val sx = if (up) pi.x + headW - sp * 0.06f else pi.x + sp * 0.06f
                var tip = stemTips[i] ?: if (up) y - 3.5f * sp else y + 3.5f * sp
                // il gambo arriva almeno alla riga centrale quando la nota è molto lontana
                if (stemTips[i] == null) {
                    val mid = yOf(4, staffTop, sp)
                    if (up && tip > mid) tip = mid
                    if (!up && tip < mid) tip = mid
                }
                prims += PLine(sx, y, sx, tip, sp * 0.12f, role)
                if (inGroup[i] == null && base <= 2) {
                    val g = when { base == 2 && up -> Smufl.FLAG8_UP; base == 2 -> Smufl.FLAG8_DOWN; up -> Smufl.FLAG16_UP; else -> Smufl.FLAG16_DOWN }
                    prims += PGlyph(sx - sp * 0.06f, tip, g, fs, role)
                }
                // legatura di valore verso la figura seguente
                if (p.tieToNext) {
                    val nx = mi.pieces.getOrNull(i + 1)?.x ?: (pi.x + pi.w + sp)
                    prims += PTie(pi.x + headW + sp * 0.2f, nx - sp * 0.2f, if (up) y + sp * 0.6f else y - sp * 0.6f, !up, sp, role)
                }
            } else if (p.tieToNext) {
                val nx = mi.pieces.getOrNull(i + 1)?.x ?: (pi.x + pi.w + sp)
                prims += PTie(pi.x + sp * 1.7f, nx - sp * 0.2f, y + sp * 0.6f, false, sp, role)
            }
        }
    }

    private fun drawTabMeasure(prims: MutableList<Prim>, mi: MeasureInfo, tabTop: Float, ts: Float, sp: Float, n: Int, song: Song, staffShown: Boolean) {
        val tabBottom = tabTop + (n - 1) * ts
        val fsz = ts * 0.92f
        val headW = sp * 1.18f
        mi.pieces.forEachIndexed { i, pi ->
            val p = pi.p
            val cx = pi.x + headW / 2
            val note = p.note
            if (note != null) {
                if (note.placed) {
                    val yy = tabTop + (n - 1 - note.string) * ts
                    val txt = if (p.tieFromPrev) "(${note.fret})" else note.fret.toString()
                    val w = fsz * 0.62f * txt.length + sp * 0.2f
                    prims += PRect(cx - w / 2, yy - ts * 0.45f, w, ts * 0.9f, Role.BG)
                    prims += PText(cx, yy + fsz * 0.36f, txt, if (p.tieFromPrev) fsz * 0.8f else fsz, if (p.tieFromPrev) Role.MUTED else Role.INK, bold = true)
                } else {
                    val yy = (tabTop + tabBottom) / 2
                    prims += PRect(cx - fsz * 0.4f, yy - ts * 0.45f, fsz * 0.8f, ts * 0.9f, Role.BG)
                    prims += PText(cx, yy + fsz * 0.36f, "?", fsz, Role.ERROR, bold = true)
                }
            }
            // ritmo sotto la tab quando il pentagramma è nascosto
            if (!staffShown) {
                val base = Durations.base(p.dur)
                val role = if (p.eventIndex < 0) Role.MUTED else Role.INK
                if (note == null) {
                    val g = when (base) { 16 -> Smufl.REST_WHOLE; 8 -> Smufl.REST_HALF; 4 -> Smufl.REST_QUARTER; 2 -> Smufl.REST_8; else -> Smufl.REST_16 }
                    prims += PGlyph(pi.x, tabBottom + sp * 2.4f, g, sp * 3, role)
                } else if (base < 16) {
                    val y0 = tabBottom + sp * 0.7f
                    val y1 = tabBottom + sp * (if (base == 8) 2.0f else 3.2f)
                    prims += PLine(cx, y0, cx, y1, sp * 0.12f, role)
                }
                if (Durations.isDotted(p.dur)) prims += PGlyph(cx + sp * 0.5f, tabBottom + sp * 2.6f, Smufl.DOT, sp * 3, role)
            }
        }
        if (!staffShown) {
            val y1 = tabBottom + sp * 3.2f
            val groups = MeasureLayouter.beamGroups(mi.m, song.beamGroupTicks)
            val grouped = groups.flatten().toSet()
            groups.forEach { idx ->
                val xs = idx.map { mi.pieces[it].x + headW / 2 }
                prims += PBeam(xs.first(), y1, xs.last(), y1, sp * 0.45f)
                idx.forEachIndexed { k, pIdx ->
                    if (Durations.base(mi.pieces[pIdx].p.dur) != 1) return@forEachIndexed
                    val next16 = k + 1 < idx.size && Durations.base(mi.pieces[idx[k + 1]].p.dur) == 1
                    val prev16 = k > 0 && Durations.base(mi.pieces[idx[k - 1]].p.dur) == 1
                    if (next16) prims += PBeam(xs[k], y1 - sp * 0.7f, xs[k + 1], y1 - sp * 0.7f, sp * 0.45f)
                    else if (!prev16) { val x2 = if (k > 0) xs[k] - sp else xs[k] + sp; prims += PBeam(min(xs[k], x2), y1 - sp * 0.7f, max(xs[k], x2), y1 - sp * 0.7f, sp * 0.45f) }
                }
            }
            mi.pieces.forEachIndexed { i, pi ->
                val base = Durations.base(pi.p.dur)
                if (pi.p.note != null && base <= 2 && i !in grouped)
                    prims += PGlyph(pi.x + headW / 2 - sp * 0.06f, y1, if (base == 2) Smufl.FLAG8_DOWN else Smufl.FLAG16_DOWN, sp * 4)
            }
        }
    }
}
