package app.bassstudio.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** Altezze come numeri MIDI (Do centrale = 60, Mi corda vuota del basso a 4 = 28). */
object Pitch {
    private val IT = listOf("Do", "Re", "Mi", "Fa", "Sol", "La", "Si")
    private val EN = listOf("C", "D", "E", "F", "G", "A", "B")
    val STEP_PC = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    fun frequency(midi: Double): Double = 440.0 * 2.0.pow((midi - 69.0) / 12.0)
    fun midiOf(freq: Double): Double = 69.0 + 12.0 * ln(freq / 440.0) / ln(2.0)

    fun stepName(step: Int, italian: Boolean) = if (italian) IT[step] else EN[step]

    fun alterSymbol(alter: Int) = when (alter) { 1 -> "♯"; -1 -> "♭"; 2 -> "𝄪"; -2 -> "𝄫"; else -> "" }

    /** Nome leggibile, es. "Mi1" o "E1". Ottava scientifica (Do4 = 60). */
    fun name(midi: Int, keyFifths: Int = 0, italian: Boolean = true, withOctave: Boolean = true): String {
        val s = Speller.spell(midi, keyFifths)
        return stepName(s.step, italian) + alterSymbol(s.alter) + if (withOctave) s.octave.toString() else ""
    }
}

data class Spelled(val step: Int, val alter: Int, val octave: Int) {
    /** Numero diatonico: ogni gradino è una riga o uno spazio del pentagramma. */
    val diatonic: Int get() = octave * 7 + step
}

/** Sceglie come scrivere una nota (Re♯ o Mi♭) secondo la tonalità. */
object Speller {
    private val SHARP_ORDER = intArrayOf(3, 0, 4, 1, 5, 2, 6) // Fa Do Sol Re La Mi Si
    private val FLAT_ORDER = intArrayOf(6, 2, 5, 1, 4, 0, 3)  // Si Mi La Re Sol Do Fa

    fun keyAlters(fifths: Int): IntArray {
        val a = IntArray(7)
        if (fifths > 0) for (i in 0 until fifths.coerceAtMost(7)) a[SHARP_ORDER[i]] = 1
        if (fifths < 0) for (i in 0 until (-fifths).coerceAtMost(7)) a[FLAT_ORDER[i]] = -1
        return a
    }

    fun spell(midi: Int, fifths: Int): Spelled {
        val pc = Math.floorMod(midi, 12)
        val key = keyAlters(fifths)
        // 1) la nota appartiene alla tonalità
        for (step in 0..6) if (Math.floorMod(Pitch.STEP_PC[step] + key[step], 12) == pc) return make(midi, step, key[step])
        // 2) nota cromatica: naturale, poi diesis (tonalità con diesis) o bemolle
        val prefs = if (fifths >= 0) intArrayOf(0, 1, -1) else intArrayOf(0, -1, 1)
        for (alter in prefs) for (step in 0..6)
            if (Math.floorMod(Pitch.STEP_PC[step] + alter, 12) == pc) return make(midi, step, alter)
        error("impossibile")
    }

    private fun make(midi: Int, step: Int, alter: Int): Spelled {
        val octave = Math.floorDiv(midi - Pitch.STEP_PC[step] - alter, 12) - 1
        return Spelled(step, alter, octave)
    }

    /** Da gradino diatonico (+ alterazione di tonalità) a MIDI. */
    fun midiOf(diatonic: Int, alter: Int): Int {
        val octave = Math.floorDiv(diatonic, 7)
        val step = Math.floorMod(diatonic, 7)
        return (octave + 1) * 12 + Pitch.STEP_PC[step] + alter
    }

    fun keyName(fifths: Int, italian: Boolean = true): String {
        // tonica maggiore: Do + 7 semitoni per ogni quinta
        val midi = 60 + Math.floorMod(fifths * 7, 12)
        val s = spell(midi, fifths)
        return Pitch.stepName(s.step, italian) + Pitch.alterSymbol(s.alter) + (if (italian) " magg." else " maj")
    }
}

/** Accordatura: altezze delle corde, dalla più grave alla più acuta. */
data class TuningPreset(val name: String, val strings: List<Int>)

object Tunings {
    val presets: Map<Int, List<TuningPreset>> = mapOf(
        4 to listOf(
            TuningPreset("Standard (Mi La Re Sol)", listOf(28, 33, 38, 43)),
            TuningPreset("Drop D (Re La Re Sol)", listOf(26, 33, 38, 43)),
            TuningPreset("Mezzo tono sotto (Mi♭)", listOf(27, 32, 37, 42)),
            TuningPreset("Un tono sotto (Re Sol Do Fa)", listOf(26, 31, 36, 41)),
            TuningPreset("Drop C (Do Sol Do Fa)", listOf(24, 31, 36, 41)),
            TuningPreset("Si basso (Si Mi La Re)", listOf(23, 28, 33, 38)),
            TuningPreset("Tenore (La Re Sol Do)", listOf(33, 38, 43, 48)),
        ),
        5 to listOf(
            TuningPreset("Standard (Si Mi La Re Sol)", listOf(23, 28, 33, 38, 43)),
            TuningPreset("Do acuto (Mi La Re Sol Do)", listOf(28, 33, 38, 43, 48)),
            TuningPreset("Drop A (La Mi La Re Sol)", listOf(21, 28, 33, 38, 43)),
            TuningPreset("Mezzo tono sotto", listOf(22, 27, 32, 37, 42)),
        ),
        6 to listOf(
            TuningPreset("Standard (Si Mi La Re Sol Do)", listOf(23, 28, 33, 38, 43, 48)),
            TuningPreset("Mezzo tono sotto", listOf(22, 27, 32, 37, 42, 47)),
            TuningPreset("Fa♯ grave (Fa♯ Si Mi La Re Sol)", listOf(18, 23, 28, 33, 38, 43)),
        ),
        7 to listOf(
            TuningPreset("Standard (Fa♯ Si Mi La Re Sol Do)", listOf(18, 23, 28, 33, 38, 43, 48)),
            TuningPreset("Si grave, Fa acuto (Si Mi La Re Sol Do Fa)", listOf(23, 28, 33, 38, 43, 48, 53)),
        ),
    )

    fun standard(strings: Int): TuningPreset = presets.getValue(strings).first()

    fun describe(strings: List<Int>, italian: Boolean = true): String =
        strings.joinToString(" ") { Pitch.name(it, 0, italian, withOctave = false) }

    fun presetName(strings: List<Int>): String? =
        presets[strings.size]?.firstOrNull { it.strings == strings }?.name
}

/** Durate in sedicesimi. */
object Durations {
    const val WHOLE = 16
    const val HALF = 8
    const val QUARTER = 4
    const val EIGHTH = 2
    const val SIXTEENTH = 1

    /** Valori scrivibili con una sola figura (con o senza punto). */
    val WRITABLE = intArrayOf(16, 12, 8, 6, 4, 3, 2, 1)

    fun base(v: Int): Int = when (v) { 12 -> 8; 6 -> 4; 3 -> 2; else -> v }
    fun isDotted(v: Int) = v == 12 || v == 6 || v == 3

    fun label(v: Int): String = when (v) {
        16 -> "semibreve"; 12 -> "minima puntata"; 8 -> "minima"; 6 -> "semiminima puntata"
        4 -> "semiminima"; 3 -> "croma puntata"; 2 -> "croma"; 1 -> "semicroma"; else -> "$v/16"
    }
}

fun nearestFret(midi: Double, open: Int) = (midi - open).roundToInt()
fun Int.absDiff(o: Int) = abs(this - o)
