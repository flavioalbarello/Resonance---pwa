package app.bassstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class CoreTest {
    private val std4 = Tunings.standard(4).strings

    @Test fun spelling() {
        assertEquals("Mi1", Pitch.name(28))
        assertEquals("E1", Pitch.name(28, italian = false))
        assertEquals("Fa♯0", Pitch.name(18))
        assertEquals("Si♭1", Pitch.name(34, keyFifths = -1))
        assertEquals("La♯1", Pitch.name(34, keyFifths = 2))
        assertEquals("Mi♭ magg.", Speller.keyName(-3))
        assertEquals(28, Speller.midiOf(Speller.spell(28, 0).diatonic, 0))
    }

    @Test fun frettingPrefersCompactHand() {
        // La1 Si1 Do♯2 Re2: su un basso a 4 resta in posizione (corda di La e di Re)
        val s = Song("x", "x", std4, events = listOf(33, 35, 37, 38).map { Event(4, Note(it)) })
        val r = Fretting.assign(s)
        val frets = r.events.map { it.note!!.fret }
        assertEquals(listOf(0, 2, 4), frets.take(3))
        assertTrue(frets.filter { it > 0 }.let { it.max() - it.min() } <= 3) // resta in una posizione
    }

    @Test fun outOfRangeNotesStayUnplaced() {
        val s = Song("x", "x", std4, events = listOf(Event(4, Note(23))))
        assertTrue(!Fretting.assign(s).events[0].note!!.placed)
        val s5 = Fretting.retune(s, Tunings.standard(5).strings, keepPitches = true)
        assertEquals(0 to 0, s5.events[0].note!!.let { it.string to it.fret })
    }

    @Test fun retuneKeepingFretsAddsLowString() {
        val s = Fretting.assign(Song("x", "x", std4, events = listOf(Event(4, Note(28)))))
        val r = Fretting.retune(s, Tunings.standard(5).strings, keepPitches = false)
        assertEquals(1, r.events[0].note!!.string) // il Mi resta il Mi
        assertEquals(28, r.events[0].note!!.midi)
    }

    @Test fun layoutSplitsAcrossBarlines() {
        val s = Song("x", "x", std4, events = listOf(Event(12, Note(28)), Event(8, Note(33))))
        val m = MeasureLayouter.layout(s)
        assertEquals(2, m.size)
        val second = m[0].pieces.last()
        assertTrue(second.tieToNext)
        assertEquals(4, second.dur)
        assertTrue(m[1].pieces.first().tieFromPrev)
        // la battuta finale è completata da pause
        assertEquals(16, m[1].pieces.sumOf { it.dur })
    }

    @Test fun asciiRoundTrip() {
        val s = Fretting.assign(Song("x", "Giro", std4, bpm = 90, events = listOf(
            Event(4, Note(28)), Event(2, Note(31)), Event(2, Note(33)), Event(4, null), Event(4, Note(40)),
            Event(8, Note(45)), Event(8, Note(38)))))
        val text = AsciiTab.export(s)
        val back = AsciiTab.parse(text).song
        assertEquals(s.events.filter { it.note != null }.map { it.note!!.midi }, back.events.filter { it.note != null }.map { it.note!!.midi })
        assertEquals(s.totalTicks, back.totalTicks)
    }

    @Test fun asciiParsesWebStyleTab() {
        val txt = """
            G|----------------|----------------|
            D|----------------|-------5---7----|
            A|------3---5-----|-5--------------|
            E|-0--------------|----------------|
        """.trimIndent()
        val p = AsciiTab.parse(txt)
        val notes = p.song.events.mapNotNull { it.note }
        assertEquals(listOf(28, 36, 38, 38, 43, 45), notes.map { it.midi })
    }

    @Test fun musicXmlHasTabTechnical() {
        val s = Fretting.assign(Song("x", "x", std4, events = listOf(Event(4, Note(28)))))
        val xml = MusicXml.export(s)
        assertTrue(xml.contains("<string>4</string><fret>0</fret>"))
        assertTrue(xml.contains("<step>E</step><octave>2</octave>"))
    }

    @Test fun yinFindsLowBString() {
        // Si0 a 30,87 Hz con armoniche: la fondamentale va trovata, non l'ottava
        val f = Pitch.frequency(23.0)
        val sr = Transcriber.SR
        val x = FloatArray(sr) { i -> val t = i.toDouble() / sr; (0.6 * sin(2 * PI * f * t) + 0.5 * sin(4 * PI * f * t) + 0.3 * sin(6 * PI * f * t)).toFloat() }
        val frames = Transcriber.analyze(x)
        val mids = frames.mapNotNull { it.midi }
        assertTrue(mids.size > frames.size * 0.8)
        val med = mids.sorted()[mids.size / 2]
        assertEquals(23.0, med, 0.3)
    }

    @Test fun transcribesSynthesizedLine() {
        // la linea suonata dal sintetizzatore deve tornare uguale dalla trascrizione
        val pattern = listOf(28 to 4, 28 to 2, 31 to 2, 33 to 4, 35 to 2, 36 to 2, 38 to 4, 33 to 4, 26 to 8, 40 to 2, 38 to 2, 36 to 4)
        val song = Song("x", "x", Tunings.standard(5).strings, bpm = 96, events = pattern.map { (m, d) -> Event(d, Note(m)) })
        val audio = Synth.render(song, sr = 44100, seed = 7)
        val mono = FloatArray(audio.pcm.size) { audio.pcm[it] / 32768f }
        val r = Transcriber.transcribe(mono, 44100, bpmOverride = 96.0)
        val got = r.notes.map { it.midi }
        assertEquals(pattern.map { it.first }, got)
        val ev = Transcriber.quantize(r.notes, 96.0, r.offset)
        val notes = ev.filter { it.note != null }
        assertEquals(pattern.map { it.second }, notes.map { it.dur })
    }

    /**
     * Un basso «vero»: la nota non si spegne di colpo, ha una coda (rilascio ~150 ms) che va dentro la pausa.
     * Prima della correzione la coda veniva presa per nota e le pause sparivano.
     */
    private fun realisticBass(events: List<Event>, bpm: Double, sr: Int = 44100, accentDownbeats: Boolean = false, measure: Int = 16, startTick: Int = 0, downbeatPhase: Int = 0): FloatArray {
        val q = 60.0 / bpm / 4
        val total = (events.sumOf { it.dur } + startTick) * q + 1.5
        val x = FloatArray((total * sr).toInt())
        var t = startTick
        events.forEach { e ->
            val n = e.note
            if (n != null) {
                val f = Pitch.frequency(n.midi.toDouble())
                val st = (t * q * sr).toInt(); val held = e.dur * q
                val amp = if (accentDownbeats && Math.floorMod(t - downbeatPhase, measure) == 0) 1.0 else 0.7
                var i = 0
                while (st + i < x.size) {
                    val time = i.toDouble() / sr
                    val env = (if (time < 0.005) time / 0.005 else 1.0) * kotlin.math.exp(-time / 1.2) *
                        (if (time > held) kotlin.math.exp(-(time - held) / 0.15) else 1.0)
                    if (env < 1e-4 && time > held) break
                    val ph = 2 * PI * f * time
                    x[st + i] += (amp * env * (0.6 * sin(ph) + 0.35 * sin(2 * ph) + 0.2 * sin(3 * ph))).toFloat() * 0.5f
                    i++
                }
            }
            t += e.dur
        }
        return x
    }

    @Test fun restsSurviveTheNoteTail() {
        val line = listOf(Event(4, Note(28)), Event(4, null), Event(2, Note(33)), Event(2, null), Event(4, Note(35)),
            Event(8, Note(40)), Event(4, null), Event(4, Note(38)))
        val audio = realisticBass(line, 100.0)
        val r = Transcriber.transcribe(audio, 44100, bpmOverride = 100.0)
        val ev = Transcriber.quantize(r.notes, 100.0, r.offset)
        assertEquals(line.map { it.note?.midi }, ev.map { it.note?.midi })
        assertEquals(line.map { it.dur }, ev.map { it.dur })
    }

    @Test fun findsTheDownbeatAfterAPickup() {
        // anacrusi di una croma, poi battute con la fondamentale lunga sul primo movimento
        val bars = listOf(28, 33, 26, 31).flatMap { r -> listOf(Event(8, Note(r)), Event(2, Note(r + 7)), Event(2, null), Event(4, Note(r + 12))) }
        val line = listOf(Event(2, Note(35))) + bars
        val audio = realisticBass(line, 96.0, accentDownbeats = true, downbeatPhase = 2)
        val r = Transcriber.transcribe(audio, 44100, bpmOverride = 96.0)
        val shift = Transcriber.downbeatShift(r.notes, 96.0, r.offset, 16)
        assertEquals(14, shift) // la croma iniziale sta sull'ultimo ottavo della battuta 0
        val ev = Transcriber.quantize(r.notes, 96.0, r.offset - shift * 60.0 / 96.0 / 4)
        assertEquals(Event(14, null), ev.first())
        val song = Song("x", "x", std4, events = ev)
        // ogni battuta dopo la prima comincia con una minima
        MeasureLayouter.layout(song).drop(1).take(4).forEach { m -> assertEquals(8, m.pieces.first().dur); assertTrue(m.pieces.first().note != null) }
    }

    @Test fun tempoEstimate() {
        val pattern = List(24) { i -> listOf(28, 31, 33, 35)[i % 4] to 2 }
        val song = Song("x", "x", std4, bpm = 120, events = pattern.map { (m, d) -> Event(d, Note(m)) })
        val audio = Synth.render(song, seed = 3)
        val r = Transcriber.transcribe(FloatArray(audio.pcm.size) { audio.pcm[it] / 32768f }, audio.sampleRate)
        assertTrue("bpm ${r.bpm}", abs(r.bpm - 120) < 3 || abs(r.bpm - 60) < 2 || abs(r.bpm - 240) < 4)
    }

    @Test fun midiFileIsValid() {
        val s = Fretting.assign(Song("x", "x", std4, bpm = 120, events = listOf(Event(4, Note(28)), Event(4, null), Event(8, Note(33)))))
        val r = MidiWriter.write(s, Voice.FINGER, speed = 0.5, click = true, countIn = true)
        val b = r.bytes
        assertEquals("MThd", String(b, 0, 4))
        assertEquals("MTrk", String(b, 14, 4))
        val len = ((b[18].toInt() and 0xFF) shl 24) or ((b[19].toInt() and 0xFF) shl 16) or ((b[20].toInt() and 0xFF) shl 8) or (b[21].toInt() and 0xFF)
        assertEquals(b.size - 22, len)
        assertTrue(b.toList().windowed(2).any { it[0] == 0xC0.toByte() && it[1] == 33.toByte() }) // basso elettrico (dita)
        assertEquals(16, r.countInTicks)
        assertEquals(60.0 / 60 / 4, r.secondsPerTick, 1e-9) // 120 BPM a metà velocità
    }

    /** La memoria sopravvive agli aggiornamenti: un brano salvato dalla 0.1 (senza campi nuovi) si apre ancora. */
    @Test fun oldSongFilesStillLoad() {
        val v01 = """{"id":"a","title":"Vecchio","tuning":[28,33,38,43],"bpm":90,"events":[{"dur":4,"note":{"midi":28,"string":0,"fret":0}}],"modified":1}"""
        val s = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.decodeFromString(Song.serializer(), v01)
        assertEquals("", s.folder)
        assertEquals(28, s.events[0].note!!.midi)
    }

    @Test fun fftRoundTrip() {
        val re = DoubleArray(16) { it.toDouble() }; val im = DoubleArray(16)
        Fft.transform(re, im, false); Fft.transform(re, im, true)
        re.forEachIndexed { i, v -> assertEquals(i.toDouble(), v, 1e-9) }
    }
}
