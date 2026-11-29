package app.bassstudio.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.bassstudio.core.Durations
import app.bassstudio.core.Event
import app.bassstudio.core.Fretting
import app.bassstudio.core.Note
import app.bassstudio.core.Pitch
import app.bassstudio.core.Song
import app.bassstudio.core.Speller
import kotlin.math.abs

enum class ViewMode { TAB, STAFF, BOTH }
enum class KeypadMode { FRETS, NOTES }

/**
 * Lo stato dell'editor. Ogni modifica passa da [edit], che tiene la cronologia per annulla/ripeti
 * e chiede il salvataggio. Il cursore può stare su un evento o subito dopo l'ultimo (dove si aggiunge).
 */
class EditorState(initial: Song, private val onChange: (Song) -> Unit) {
    var song by mutableStateOf(initial); private set
    var selected by mutableIntStateOf(initial.events.size)
    var selString by mutableIntStateOf(0)
    var curDur by mutableIntStateOf(Durations.QUARTER)
    var dotted by mutableStateOf(false)
    var viewMode by mutableStateOf(ViewMode.BOTH)
    var keypad by mutableStateOf(KeypadMode.FRETS)
    var playing by mutableIntStateOf(-1)
    var octaveShift by mutableIntStateOf(0)
    var message by mutableStateOf<String?>(null)

    private val undo = ArrayDeque<Song>()
    private val redo = ArrayDeque<Song>()
    private var lastDigitAt = 0L
    private var lastDigitIndex = -1

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    private val atEnd get() = selected >= song.events.size
    val selectedEvent: Event? get() = song.events.getOrNull(selected)
    private val inputDur get() = if (dotted) curDur + curDur / 2 else curDur

    fun edit(new: Song) {
        if (new == song) return
        undo.addLast(song); if (undo.size > 200) undo.removeFirst()
        redo.clear()
        song = new
        selected = selected.coerceIn(0, song.events.size)
        onChange(song)
    }

    fun undo() { val s = undo.removeLastOrNull() ?: return; redo.addLast(song); song = s; selected = selected.coerceIn(0, s.events.size); onChange(s) }
    fun redo() { val s = redo.removeLastOrNull() ?: return; undo.addLast(song); song = s; selected = selected.coerceIn(0, s.events.size); onChange(s) }

    fun select(index: Int, string: Int? = null) {
        selected = index.coerceIn(0, song.events.size)
        string?.let { selString = it }
        selectedEvent?.let { e ->
            e.note?.takeIf { it.placed && string == null }?.let { selString = it.string }
            if (e.dur in Durations.WRITABLE) { curDur = Durations.base(e.dur); dotted = Durations.isDotted(e.dur) }
        }
        lastDigitIndex = -1
    }

    fun move(d: Int) = select(selected + d)

    fun moveString(d: Int) { selString = (selString + d).coerceIn(0, song.tuning.size - 1) }

    private fun replaceAt(i: Int, e: Event): Song = song.copy(events = song.events.toMutableList().also { it[i] = e })

    private fun putNote(note: Note) {
        if (atEnd) {
            edit(song.copy(events = song.events + Event(inputDur, note)))
            selected = song.events.size
        } else edit(replaceAt(selected, selectedEvent!!.copy(note = note)))
    }

    /** Tastierino dei tasti: due cifre di fila sulla stessa nota diventano un numero (1, 2 → 12). */
    fun digit(d: Int) {
        val now = System.currentTimeMillis()
        val targetIndex = if (atEnd) song.events.size else selected
        val prevIndex = if (atEnd) song.events.size - 1 else selected
        val prevNote = song.events.getOrNull(prevIndex)?.note
        if (now - lastDigitAt < 1300 && lastDigitIndex == prevIndex && prevNote != null && prevNote.string == selString) {
            val combined = prevNote.fret * 10 + d
            if (combined <= song.maxFret && prevNote.fret in 1..2) {
                val n = prevNote.copy(fret = combined, midi = song.tuning[selString] + combined, fixed = true)
                val e = song.events[prevIndex]
                edit(replaceAt(prevIndex, e.copy(note = n)))
                lastDigitAt = 0; lastDigitIndex = -1
                return
            }
        }
        val n = Note(song.tuning[selString] + d, selString, d, fixed = true)
        putNote(n)
        lastDigitAt = now; lastDigitIndex = targetIndex
    }

    /** Tastierino delle note: sceglie l'ottava più vicina alla nota precedente, dentro l'estensione. */
    fun noteName(step: Int) {
        val key = Speller.keyAlters(song.keyFifths)
        val ref = (selectedEvent?.note ?: song.events.take(selected).lastOrNull { it.note != null }?.note)?.midi
            ?: (song.tuning.first() + 8)
        val low = song.tuning.first(); val high = song.tuning.last() + song.maxFret
        val cands = (-1..8).map { o -> (o + 1) * 12 + Pitch.STEP_PC[step] + key[step] }.filter { it in low..high }
        var midi = cands.minByOrNull { abs(it - ref) } ?: return
        midi += octaveShift * 12
        octaveShift = 0
        setPitch(midi)
    }

    fun setPitch(midi: Int) {
        val n = Note(midi)
        val before = song
        putNote(n)
        if (song != before) edit2(Fretting.assign(song))
        selectedEvent?.note?.takeIf { it.placed }?.let { selString = it.string }
    }

    /** Come edit, ma nello stesso passo di annullamento del precedente. */
    private fun edit2(new: Song) { song = new; onChange(new) }

    fun semitone(d: Int) {
        val e = selectedEvent ?: return
        val n = e.note ?: return
        edit(replaceAt(selected, e.copy(note = Note(n.midi + d))))
        edit2(Fretting.assign(song))
    }

    fun setDuration(base: Int) {
        curDur = base
        if (!atEnd) edit(replaceAt(selected, selectedEvent!!.copy(dur = if (dotted) base + base / 2 else base)))
    }

    fun toggleDot() {
        dotted = !dotted
        if (!atEnd) edit(replaceAt(selected, selectedEvent!!.copy(dur = inputDur)))
    }

    fun rest() {
        if (atEnd) { edit(song.copy(events = song.events + Event(inputDur, null))); selected = song.events.size }
        else edit(replaceAt(selected, selectedEvent!!.copy(note = null)))
    }

    fun delete() {
        if (atEnd) {
            if (song.events.isEmpty()) return
            edit(song.copy(events = song.events.dropLast(1))); selected = song.events.size
        } else edit(song.copy(events = song.events.toMutableList().also { it.removeAt(selected) }))
    }

    fun insert() {
        if (atEnd) return
        edit(song.copy(events = song.events.toMutableList().also { it.add(selected, Event(inputDur, null)) }))
    }

    fun noteToOtherString(dir: Int) {
        val e = selectedEvent ?: return
        val n = e.note ?: return
        val moved = Fretting.moveString(n, song.tuning, song.maxFret, dir)
        if (moved == null) { message = "Su quella corda la nota non c'è"; return }
        edit(replaceAt(selected, e.copy(note = moved))); selString = moved.string
    }

    /** Tocco sul pentagramma di una nota già selezionata: l'altezza segue il dito. */
    fun staffTap(index: Int, diatonic: Int) {
        if (index != selected || index >= song.events.size) { select(index); return }
        val key = Speller.keyAlters(song.keyFifths)
        val midi = Speller.midiOf(diatonic, key[Math.floorMod(diatonic, 7)])
        setPitch(midi)
    }

    fun tabTap(index: Int, string: Int) {
        select(index, string)
    }

    fun reassignAll(avoidOpen: Boolean, preferLow: Boolean) {
        edit(Fretting.assign(song, Fretting.Style(preferLow = preferLow, avoidOpen = avoidOpen), keepFixed = false))
        message = "Tablatura ricalcolata dallo spartito"
    }

    fun update(f: (Song) -> Song) = edit(f(song))

    /**
     * Sposta tutte le stanghette di un sedicesimo: si allunga (o accorcia) la pausa iniziale.
     * Serve quando la trascrizione ha messo l'«uno» nel posto sbagliato.
     */
    fun shiftBars(dir: Int) {
        val ev = song.events.toMutableList()
        val lead = ev.firstOrNull()?.takeIf { it.note == null }
        if (dir > 0) {
            if (lead != null) ev[0] = lead.copy(dur = lead.dur + 1) else ev.add(0, Event(1, null))
        } else {
            if (lead == null) { message = "Non c'è una pausa iniziale da accorciare"; return }
            if (lead.dur > 1) ev[0] = lead.copy(dur = lead.dur - 1) else ev.removeAt(0)
        }
        edit(song.copy(events = ev))
    }
}
