package app.bassstudio.core

import kotlin.math.abs

enum class Area(val label: String) { TECNICA("Tecnica"), CLASSICA("Armonia classica"), MODALE("Armonia modale") }

/** Per gli esercizi di tecnica il parametro è la posizione (tasto), per gli altri la tonica. */
enum class Param { KEY, POSITION }

/**
 * Un esercizio è una ricetta: dato lo strumento (accordatura) e un parametro, genera la linea.
 * Così ogni esercizio vale per 4, 5, 6 o 7 corde e per tutte le tonalità.
 */
class ExerciseDef(
    val id: String,
    val area: Area,
    val level: Int,
    val title: String,
    val focus: String,
    val theory: String,
    val param: Param,
    val startBpm: Int,
    val goalBpm: Int,
    /** Tonalità da mostrare in chiave, data la tonica (classe d'altezza 0–11). */
    val keyOf: (Int) -> Int = { 0 },
    val build: (Ctx) -> List<Event>,
)

data class Ctx(val tuning: List<Int>, val maxFret: Int, val root: Int, val position: Int) {
    val n get() = tuning.size
    /** La tonica più grave suonabile. */
    val lowRoot: Int get() { var m = tuning[0]; while (Math.floorMod(m, 12) != root) m++; return m }
}

@kotlinx.serialization.Serializable
data class Progress(val best: Int = 0, val sessions: Int = 0, val lastParam: Int = -1, val lastDay: Long = 0)

object Scales {
    val MAJOR = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    val NAT_MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 10)
    val HARM_MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 11)
    val MEL_MINOR = intArrayOf(0, 2, 3, 5, 7, 9, 11)
    val PENTA_MINOR = intArrayOf(0, 3, 5, 7, 10)
    val BLUES = intArrayOf(0, 3, 5, 6, 7, 10)
    val PENTA_MAJOR = intArrayOf(0, 2, 4, 7, 9)

    data class Mode(val name: String, val degree: Int, val charIndex: Int, val text: String)
    val MODES = listOf(
        Mode("Ionico", 0, 3, "È la scala maggiore. La 4ª giusta sopra la 3ª maggiore è la nota «delicata»: di passaggio, non di sosta."),
        Mode("Dorico", 1, 5, "Minore con la 6ª MAGGIORE: è lei che lo distingue dall'eolio. Suono di tanto funk, soul e jazz modale. Accordo: m7 (m6)."),
        Mode("Frigio", 2, 1, "Minore con la 2ª MINORE (♭2), un semitono sopra la tonica: suono spagnolo, metal. Accordo: m7, sus♭9."),
        Mode("Lidio", 3, 3, "Maggiore con la 4ª AUMENTATA (♯4): suono sospeso, luminoso, da colonna sonora. Accordo: maj7♯11."),
        Mode("Misolidio", 4, 6, "Maggiore con la 7ª MINORE (♭7): il modo del blues-rock e del funk. Accordo: 7 (dominante) senza risolvere."),
        Mode("Eolio", 5, 5, "La minore naturale: la ♭6 la separa dal dorico. Accordo: m7."),
        Mode("Locrio", 6, 4, "♭2 e soprattutto ♭5: la tonica non è stabile. Accordo: m7♭5 (semidiminuito), quello del II nel II–V–I minore."),
    )
    fun mode(i: Int): IntArray { val d = MODES[i].degree; return IntArray(7) { Math.floorMod(MAJOR[(d + it) % 7] - MAJOR[d], 12) } }

    /** Gradino k della scala (anche oltre l'ottava o sotto la tonica) → MIDI. */
    fun step(root: Int, sc: IntArray, k: Int): Int = root + 12 * Math.floorDiv(k, sc.size) + sc[Math.floorMod(k, sc.size)]

    /** Tonalità maggiore → numero di alterazioni in chiave (fra -6 e +6, la grafia più comune). */
    fun fifthsOfMajor(pc: Int): Int = intArrayOf(0, -5, 2, -3, 4, -1, 6, 1, -4, 3, -2, 5)[Math.floorMod(pc, 12)]
    fun fifthsOfMinor(pc: Int) = fifthsOfMajor(pc + 3)
    fun fifthsOfMode(pc: Int, mode: Int) = fifthsOfMajor(pc - MAJOR[MODES[mode].degree])

    /** Circolo delle quinte: l'ordine in cui ruotano le tonalità suggerite. */
    val CIRCLE = intArrayOf(0, 7, 5, 2, 10, 9, 3, 4, 8, 11, 1, 6)
}

private class Line {
    val ev = mutableListOf<Event>()
    fun n(midi: Int, dur: Int = 2) = apply { ev += Event(dur, Note(midi)) }
    fun at(string: Int, fret: Int, tuning: List<Int>, dur: Int = 2) = apply { ev += Event(dur, Note(tuning[string] + fret, string, fret, fixed = true)) }
    fun rest(d: Int) = apply { if (d > 0) ev += Event(d, null) }
    /** Chiude con la tonica lunga e completa la battuta. */
    fun end(midi: Int?, measure: Int = 16): List<Event> {
        var t = ev.sumOf { it.dur }
        val left = Math.floorMod(measure - t % measure, measure)
        if (midi != null) {
            val d = if (left >= 4) left else left + measure
            ev += Event(d, Note(midi)); t += d
        } else rest(left)
        return ev
    }
}

object Exercises {
    private fun scaleUpDown(c: Ctx, sc: IntArray, maxOct: Int = 2): List<Event> {
        val r = c.lowRoot
        val oct = if (maxOct >= 2 && r + 24 <= c.tuning.last() + 12) 2 else 1
        val up = (0 until sc.size * oct).map { Scales.step(r, sc, it) }
        val l = Line()
        up.forEach { l.n(it) }
        l.n(r + 12 * oct)
        up.drop(1).reversed().forEach { l.n(it) }
        return l.end(r)
    }

    private fun pentaBlues(c: Ctx): List<Event> {
        val r = c.lowRoot; val l = Line()
        for (sc in listOf(Scales.PENTA_MINOR, Scales.BLUES)) {
            (0..sc.size).forEach { l.n(Scales.step(r, sc, it)) }
            (sc.size - 1 downTo 1).forEach { l.n(Scales.step(r, sc, it)) }
            l.n(r, 4)
            l.rest(Math.floorMod(16 - l.ev.sumOf { it.dur } % 16, 16))
        }
        return l.end(r)
    }

    private fun melodicMinor(c: Ctx): List<Event> {
        val r = c.lowRoot
        val l = Line()
        (0 until 7).forEach { l.n(Scales.step(r, Scales.MEL_MINOR, it)) }
        l.n(r + 12)
        (6 downTo 1).forEach { l.n(Scales.step(r, Scales.NAT_MINOR, it)) } // scendendo: naturale
        return l.end(r)
    }

    private fun thirds(c: Ctx, sc: IntArray): List<Event> {
        val r = c.lowRoot; val l = Line()
        (0 until 7).forEach { k -> l.n(Scales.step(r, sc, k)); l.n(Scales.step(r, sc, k + 2)) }
        (7 downTo 1).forEach { k -> l.n(Scales.step(r, sc, k + 2)); l.n(Scales.step(r, sc, k)) }
        return l.end(r)
    }

    private fun diatonicTriads(c: Ctx, sc: IntArray): List<Event> {
        val r = c.lowRoot; val l = Line()
        (0 until 7).forEach { d -> listOf(0, 2, 4, 2).forEach { l.n(Scales.step(r, sc, d + it)) } }
        listOf(7, 4, 2).forEach { l.n(Scales.step(r, sc, it)) }
        return l.end(r)
    }

    private fun diatonicSevenths(c: Ctx, sc: IntArray): List<Event> {
        val r = c.lowRoot; val l = Line()
        (0 until 7).forEach { d -> listOf(0, 2, 4, 6).forEach { l.n(Scales.step(r, sc, d + it)) } }
        return l.end(r + 12)
    }

    /** La fondamentale dell'accordo più vicina alla precedente, dentro l'estensione. */
    private fun nearRoot(pc: Int, prev: Int, c: Ctx): Int {
        val lo = c.tuning[0]; val hi = c.tuning[0] + 17
        return (lo..hi).filter { Math.floorMod(it, 12) == Math.floorMod(pc, 12) }.minBy { abs(it - prev) }
    }

    private fun twoFiveOne(c: Ctx): List<Event> {
        val k = c.root
        val chords = listOf(Triple(k + 2, intArrayOf(0, 3, 7, 10), "ii7"), Triple(k + 7, intArrayOf(0, 4, 7, 10), "V7"),
            Triple(k, intArrayOf(0, 4, 7, 11), "Imaj7"), Triple(k, intArrayOf(0, 4, 7, 11), "Imaj7"))
        val l = Line()
        var prev = c.lowRoot + 2
        val roots = mutableListOf<Int>()
        chords.forEach { (pc, _, _) -> prev = nearRoot(pc, prev, c); roots += prev }
        // giro 1: arpeggi; giro 2: il 4° movimento è un avvicinamento cromatico alla fondamentale seguente
        repeat(2) { pass ->
            chords.forEachIndexed { i, (_, iv, _) ->
                val rt = roots[i]
                l.n(rt + iv[0], 4); l.n(rt + iv[1], 4); l.n(rt + iv[2], 4)
                val next = roots.getOrNull(i + 1) ?: roots[0]
                if (pass == 1) l.n(if (next > rt + iv[2]) next - 1 else next + 1, 4) else l.n(rt + iv[3], 4)
            }
        }
        return l.end(roots[2])
    }

    private fun turnaround(c: Ctx): List<Event> {
        val k = c.root; val l = Line()
        var prev = c.lowRoot
        val roots = listOf(k, k + 9, k + 5, k + 7).map { prev = nearRoot(it, prev, c); prev }
        repeat(2) { roots.forEach { rt -> listOf(0, 7, 12, 7).forEach { l.n(rt + it, 4) } } }
        return l.end(roots[0])
    }

    private fun modeExercise(c: Ctx, mode: Int): List<Event> {
        val sc = Scales.mode(mode)
        val r = c.lowRoot
        val l = Line()
        // scala, un'ottava su e giù
        (0..7).forEach { l.n(Scales.step(r, sc, it)) }
        (6 downTo 1).forEach { l.n(Scales.step(r, sc, it)) }
        l.n(r, 4)
        // groove: tonica, quinta, ottava e la nota caratteristica in evidenza
        val ch = Scales.MODES[mode].charIndex
        repeat(4) { bar ->
            l.n(r, 2); l.n(r, 1); l.n(r, 1); l.n(Scales.step(r, sc, 4), 2); l.n(r + 12, 2)
            l.n(Scales.step(r, sc, ch + if (ch < 4) 7 else 0), 4)
            l.n(Scales.step(r, sc, if (bar % 2 == 0) 6 else 2), 2); l.n(Scales.step(r, sc, 4), 2)
        }
        return l.end(r)
    }

    private fun relativeModes(c: Ctx): List<Event> {
        val r = c.lowRoot; val l = Line()
        (0 until 7).forEach { d -> (0..7).forEach { l.n(Scales.step(r, Scales.MAJOR, d + it)) } }
        return l.end(r)
    }

    // ---- tecnica: posizioni scritte a mano, la tab è l'esercizio ----
    private fun chromatic(c: Ctx): List<Event> {
        val p = c.position; val l = Line()
        for (s in 0 until c.n) for (f in p until p + 4) l.at(s, f, c.tuning, 1)
        for (s in c.n - 1 downTo 0) for (f in p + 3 downTo p) l.at(s, f, c.tuning, 1)
        return l.end(null)
    }

    private val PERMS = listOf(intArrayOf(0, 2, 1, 3), intArrayOf(0, 1, 3, 2), intArrayOf(0, 3, 2, 1), intArrayOf(1, 3, 0, 2))
    private fun permutations(c: Ctx): List<Event> {
        val p = c.position; val l = Line()
        PERMS.forEachIndexed { i, perm ->
            val strings = if (i % 2 == 0) (0 until c.n) else (c.n - 1 downTo 0)
            for (s in strings) perm.forEach { l.at(s, p + it, c.tuning, 1) }
        }
        return l.end(null)
    }

    private fun repeated(c: Ctx): List<Event> {
        val p = c.position; val l = Line()
        for (s in (0 until c.n) + (c.n - 2 downTo 0)) {
            repeat(4) { l.at(s, p, c.tuning, 1) }
            repeat(4) { l.at(s, p + 2, c.tuning, 1) }
        }
        return l.end(null)
    }

    private fun octaves(c: Ctx): List<Event> {
        val p = c.position; val l = Line()
        for (s in 0..c.n - 3) for (f in listOf(p, p + 2, p + 4, p + 2)) { l.at(s, f, c.tuning); l.at(s + 2, f + 2, c.tuning) }
        return l.end(null)
    }

    private fun stringSkip(c: Ctx): List<Event> {
        val p = c.position; val l = Line()
        for (s in 0..c.n - 3) {
            for (f in p until p + 4) { l.at(s, f, c.tuning, 1); l.at(s + 2, f, c.tuning, 1) }
            for (f in p + 3 downTo p) { l.at(s + 2, f, c.tuning, 1); l.at(s, f, c.tuning, 1) }
        }
        return l.end(null)
    }

    /** Scala maggiore su una corda sola: obbliga a spostare la mano lungo il manico. */
    private fun oneString(c: Ctx): List<Event> {
        val s = 1.coerceAtMost(c.n - 1)
        val f0 = Math.floorMod(c.root - c.tuning[s], 12)
        val l = Line()
        val frets = (0..7).map { f0 + Scales.step(0, Scales.MAJOR, it) }
        frets.forEach { l.at(s, it, c.tuning) }
        frets.dropLast(1).reversed().dropLast(1).forEach { l.at(s, it, c.tuning) }
        return l.end(c.tuning[s] + f0)
    }

    val all: List<ExerciseDef> = listOf(
        // TECNICA
        ExerciseDef("t-crom", Area.TECNICA, 1, "Cromatico 1-2-3-4",
            "Un dito per tasto, le dita restano vicine alla tastiera. Ogni nota stacca netta dalla precedente.",
            "Costruisce l'indipendenza delle dita e la posizione «un dito per tasto», base di tutto il resto.",
            Param.POSITION, 60, 120, build = ::chromatic),
        ExerciseDef("t-alt", Area.TECNICA, 1, "Alternanza indice–medio",
            "Mano destra: alterna sempre i-m, anche cambiando corda. Volume identico fra le due dita.",
            "La regolarità del pizzicato conta più della velocità: registra e ascolta se le note sono tutte uguali.",
            Param.POSITION, 60, 110, build = ::repeated),
        ExerciseDef("t-perm", Area.TECNICA, 2, "Permutazioni («ragno»)",
            "Quattro ordini diversi delle dita. Le dita che non suonano restano appoggiate, senza alzarsi.",
            "Le permutazioni rompono l'abitudine 1-2-3-4 e allenano il 4° dito, il più debole.",
            Param.POSITION, 50, 110, build = ::permutations),
        ExerciseDef("t-ott", Area.TECNICA, 2, "Ottave",
            "Indice sulla nota bassa, mignolo (o anulare) sull'ottava. Smorza la corda che non suona.",
            "La forma d'ottava è la forma più usata nel basso funk e disco, e il riferimento per orientarsi sul manico.",
            Param.POSITION, 60, 120, build = ::octaves),
        ExerciseDef("t-salto", Area.TECNICA, 3, "Salto di corda",
            "Si salta una corda: la mano destra non deve «trascinare» sulla corda in mezzo. Smorzamento con la mano sinistra.",
            "Allena precisione della mano destra e controllo del rumore: le corde che non suonano devono tacere.",
            Param.POSITION, 50, 100, build = ::stringSkip),
        ExerciseDef("t-1corda", Area.TECNICA, 3, "Scala su una corda (spostamenti)",
            "Spostamenti di posizione puliti, senza glissato udibile. Guarda il tasto d'arrivo prima di muoverti.",
            "Toni e semitoni diventano distanze fisiche: 2 tasti = tono, 1 tasto = semitono.",
            Param.KEY, 50, 100, keyOf = Scales::fifthsOfMajor, build = ::oneString),
        // ARMONIA CLASSICA
        ExerciseDef("c-magg", Area.CLASSICA, 1, "Scala maggiore",
            "Dì (o pensa) il nome delle note mentre suoni. Diteggiatura in posizione, senza corde vuote se riesci.",
            "Formula T T S T T T S. È il metro di misura di tutte le altre scale e dei modi.",
            Param.KEY, 60, 120, keyOf = Scales::fifthsOfMajor, build = { scaleUpDown(it, Scales.MAJOR) }),
        ExerciseDef("c-min", Area.CLASSICA, 1, "Scala minore naturale",
            "Confrontala con la maggiore della stessa tonica: cambiano 3ª, 6ª e 7ª.",
            "Formula T S T T S T T. Ha le stesse note della maggiore una 3ª minore sopra (relativa): La minore = Do maggiore.",
            Param.KEY, 60, 120, keyOf = Scales::fifthsOfMinor, build = { scaleUpDown(it, Scales.NAT_MINOR) }),
        ExerciseDef("c-giro", Area.CLASSICA, 2, "Giro I–vi–IV–V (1-5-8-5)",
            "Fondamentale, quinta, ottava: la forma è uguale su ogni accordo, cambia solo dove parte.",
            "Il giro armonico più usato nella musica tonale. Il basso definisce l'accordo suonando fondamentale e quinta.",
            Param.KEY, 70, 120, keyOf = Scales::fifthsOfMajor, build = ::turnaround),
        ExerciseDef("c-terze", Area.CLASSICA, 2, "Terze diatoniche",
            "Ogni coppia è una terza: maggiore o minore secondo il grado. Ascolta la differenza.",
            "Le terze impilate formano gli accordi: questo esercizio prepara gli arpeggi.",
            Param.KEY, 60, 110, keyOf = Scales::fifthsOfMajor, build = { thirds(it, Scales.MAJOR) }),
        ExerciseDef("c-triadi", Area.CLASSICA, 2, "Arpeggi delle triadi diatoniche",
            "1-3-5-3 su ogni grado. Qualità: I maggiore, ii minore, iii minore, IV maggiore, V maggiore, vi minore, vii° diminuita.",
            "Gli accordi della tonalità nascono dalla scala, prendendo una nota sì e una no.",
            Param.KEY, 60, 110, keyOf = Scales::fifthsOfMajor, build = { diatonicTriads(it, Scales.MAJOR) }),
        ExerciseDef("c-armon", Area.CLASSICA, 3, "Minore armonica",
            "Il salto di 2ª aumentata fra 6ª e 7ª: tre semitoni, attenzione alla diteggiatura.",
            "La 7ª alzata crea la sensibile e quindi l'accordo di V maggiore (dominante) anche in minore.",
            Param.KEY, 60, 110, keyOf = Scales::fifthsOfMinor, build = { scaleUpDown(it, Scales.HARM_MINOR, 1) }),
        ExerciseDef("c-melod", Area.CLASSICA, 3, "Minore melodica",
            "Salendo 6ª e 7ª alzate, scendendo torna naturale (uso classico).",
            "Toglie la 2ª aumentata dell'armonica tenendo la sensibile. Nel jazz si usa uguale nei due sensi.",
            Param.KEY, 60, 110, keyOf = Scales::fifthsOfMinor, build = ::melodicMinor),
        ExerciseDef("c-sett", Area.CLASSICA, 3, "Arpeggi delle quadriadi (settime)",
            "1-3-5-7 su ogni grado: Imaj7, ii m7, iii m7, IVmaj7, V7, vi m7, vii m7♭5.",
            "Le quadriadi sono il vocabolario del jazz e del pop moderno: ogni grado ha la sua qualità.",
            Param.KEY, 60, 110, keyOf = Scales::fifthsOfMajor, build = { diatonicSevenths(it, Scales.MAJOR) }),
        ExerciseDef("c-251", Area.CLASSICA, 4, "II–V–I con avvicinamenti",
            "Prima volta: arpeggi a semiminime. Seconda volta: il 4° movimento è un semitono sopra o sotto la fondamentale che arriva.",
            "La cadenza più importante del jazz. L'avvicinamento cromatico è il primo passo verso il walking bass.",
            Param.KEY, 70, 130, keyOf = Scales::fifthsOfMajor, build = ::twoFiveOne),
        // ARMONIA MODALE
        ExerciseDef("m-penta", Area.MODALE, 1, "Pentatonica minore e blues",
            "Prima la pentatonica, poi aggiungi la ♭5 (blue note) di passaggio.",
            "Cinque note senza semitoni: non «sbaglia» mai sopra un accordo minore o un blues.",
            Param.KEY, 60, 120, keyOf = Scales::fifthsOfMinor, build = ::pentaBlues),
        ExerciseDef("m-pentaM", Area.MODALE, 1, "Pentatonica maggiore",
            "Stessa forma della minore, partendo dalla 6ª: Do maggiore pentatonica = La minore pentatonica.",
            "Il suono del country e del soul: scala maggiore senza 4ª e 7ª.",
            Param.KEY, 60, 120, keyOf = Scales::fifthsOfMajor, build = { scaleUpDown(it, Scales.PENTA_MAJOR) }),
        ExerciseDef("m-rel", Area.MODALE, 2, "I modi della scala maggiore",
            "La stessa scala fatta partire da ciascun grado: sette colori con le stesse sette note.",
            "Approccio relativo: Re dorico, Mi frigio, Fa lidio… hanno le note di Do maggiore. Cambia il centro.",
            Param.KEY, 60, 110, keyOf = Scales::fifthsOfMajor, build = ::relativeModes),
    ) + listOf(1 to 2, 4 to 2, 3 to 3, 2 to 3, 0 to 3, 5 to 3, 6 to 4).map { (m, lv) ->
        val md = Scales.MODES[m]
        ExerciseDef("m-${md.name.lowercase()}", Area.MODALE, lv, "Modo ${md.name} (parallelo)",
            "Scala, poi quattro battute di groove: la nota lunga sul 3° movimento è la nota caratteristica. Falla sentire.",
            md.text + " Approccio parallelo: stessa tonica, cambia il colore.",
            Param.KEY, 60, 110, keyOf = { Scales.fifthsOfMode(it, m) }, build = { modeExercise(it, m) })
    }

    fun byId(id: String) = all.first { it.id == id }

    fun song(def: ExerciseDef, tuning: List<Int>, param: Int, bpm: Int, maxFret: Int = 24): Song {
        val ctx = Ctx(tuning, maxFret, root = if (def.param == Param.KEY) param else 0, position = if (def.param == Param.POSITION) param else 1)
        val events = def.build(ctx)
        val s = Song(id = "", title = def.title + " · " + paramLabel(def, param, true), tuning = tuning, bpm = bpm,
            keyFifths = if (def.param == Param.KEY) def.keyOf(param) else 0, maxFret = maxFret, events = events)
        return Fretting.assign(s, Fretting.Style(preferLow = true))
    }

    fun paramLabel(def: ExerciseDef, param: Int, italian: Boolean): String =
        if (def.param == Param.POSITION) "$param° tasto"
        else Pitch.name(60 + param, def.keyOf(param), italian, withOctave = false)
}

/** La guida: cosa fare oggi, in che tonalità, a che velocità. */
object Coach {
    fun progressOf(map: Map<String, Progress>, id: String) = map[id] ?: Progress()

    fun done(def: ExerciseDef, p: Progress) = p.best >= def.goalBpm

    /** Per ogni area: il primo esercizio non ancora portato all'obiettivo, in ordine di livello. */
    fun next(area: Area, map: Map<String, Progress>): ExerciseDef {
        val list = Exercises.all.filter { it.area == area }.sortedBy { it.level }
        return list.firstOrNull { !done(it, progressOf(map, it.id)) }
            ?: list.minBy { progressOf(map, it.id).lastDay } // tutto fatto: ripasso del più trascurato
    }

    fun today(map: Map<String, Progress>) = Area.entries.map { next(it, map) }

    fun suggestedParam(def: ExerciseDef, p: Progress): Int =
        if (def.param == Param.POSITION) listOf(1, 5, 3, 7, 2, 9)[p.sessions % 6]
        else Scales.CIRCLE[p.sessions % 12]

    fun suggestedBpm(def: ExerciseDef, p: Progress): Int =
        if (p.best <= 0) def.startBpm else minOf(def.goalBpm, p.best + 4)

    fun record(p: Progress, bpm: Int, param: Int, now: Long) =
        p.copy(best = maxOf(p.best, bpm), sessions = p.sessions + 1, lastParam = param, lastDay = now)

    /** Livello raggiunto in un'area: il più alto con tutti gli esercizi all'obiettivo, +1. */
    fun level(area: Area, map: Map<String, Progress>): Int {
        val byLevel = Exercises.all.filter { it.area == area }.groupBy { it.level }.toSortedMap()
        var lv = 1
        for ((l, defs) in byLevel) { if (defs.all { done(it, progressOf(map, it.id)) }) lv = l + 1 else break }
        return lv
    }
}
