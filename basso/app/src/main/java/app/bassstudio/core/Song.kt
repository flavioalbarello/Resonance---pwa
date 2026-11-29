package app.bassstudio.core

import kotlinx.serialization.Serializable

/**
 * Una nota. string: indice della corda (0 = la più grave), fret: tasto. -1 = non assegnata
 * (fuori dall'estensione dello strumento). fixed: la posizione l'ha scelta l'utente nella tab,
 * l'ottimizzatore non la tocca.
 */
@Serializable
data class Note(val midi: Int, val string: Int = -1, val fret: Int = -1, val fixed: Boolean = false) {
    val placed: Boolean get() = string >= 0 && fret >= 0
}

/** Un evento della linea: una nota o una pausa, con durata in sedicesimi. */
@Serializable
data class Event(val dur: Int, val note: Note? = null)

@Serializable
data class Song(
    val id: String,
    val title: String,
    val tuning: List<Int>,
    val bpm: Int = 100,
    val beats: Int = 4,
    val beatUnit: Int = 4,
    val keyFifths: Int = 0,
    val maxFret: Int = 24,
    val events: List<Event> = emptyList(),
    val modified: Long = 0,
    /** Audio di partenza (uri) e dove cade il primo movimento, per riascoltarlo in sincrono. */
    val source: String = "",
    val sourceOffset: Double = 0.0,
    val sourceBpm: Double = 0.0,
    /** Cartella (progetto) in cui sta il brano; vuoto = fuori dalle cartelle. */
    val folder: String = "",
) {
    val measureTicks: Int get() = beats * 16 / beatUnit
    val totalTicks: Int get() = events.sumOf { it.dur }
    /** Raggruppamento per le travature: un movimento (o un movimento puntato nei tempi composti). */
    val beamGroupTicks: Int get() = when {
        beatUnit == 8 && beats % 3 == 0 -> 6
        beatUnit == 8 -> 2
        beatUnit == 2 -> 8
        else -> 4
    }

    fun startTick(index: Int): Int { var t = 0; for (i in 0 until index) t += events[i].dur; return t }

    fun eventAtTick(tick: Int): Int {
        var t = 0
        events.forEachIndexed { i, e -> if (tick < t + e.dur) return i; t += e.dur }
        return -1
    }
}
