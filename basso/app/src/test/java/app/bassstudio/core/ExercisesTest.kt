package app.bassstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExercisesTest {
    /** Ogni esercizio, su ogni strumento e in ogni tonalità: tutto suonabile, battute complete. */
    @Test fun everyExerciseIsPlayableEverywhere() {
        for (n in 4..7) for (t in Tunings.presets.getValue(n)) for (def in Exercises.all) {
            val params = if (def.param == Param.KEY) (0..11) else (1..9)
            for (p in params) {
                val s = Exercises.song(def, t.strings, p, 80)
                val where = "${def.id} ${t.name} p=$p"
                assertTrue("vuoto $where", s.events.any { it.note != null })
                assertTrue("durate $where", s.events.all { it.dur > 0 })
                assertEquals("battute $where", 0, s.totalTicks % s.measureTicks)
                val bad = s.events.mapNotNull { it.note }.filter { !it.placed }
                assertTrue("fuori estensione $where: ${bad.map { it.midi }}", bad.isEmpty())
            }
        }
    }

    @Test fun modesHaveTheRightNotes() {
        // Re dorico = note di Do maggiore, in chiave nessuna alterazione
        assertEquals(listOf(0, 2, 3, 5, 7, 9, 10), Scales.mode(1).toList())
        assertEquals(0, Scales.fifthsOfMode(2, 1))
        assertEquals(listOf(0, 2, 4, 6, 7, 9, 11), Scales.mode(3).toList()) // lidio: ♯4
        assertEquals(1, Scales.fifthsOfMode(0, 3)) // Do lidio: un diesis (Fa♯)
        assertEquals(-3, Scales.fifthsOfMinor(0)) // Do minore: tre bemolli
    }

    @Test fun coachMovesOnWhenGoalReached() {
        val first = Coach.next(Area.TECNICA, emptyMap())
        assertEquals("t-crom", first.id)
        val p = Coach.record(Progress(), first.goalBpm, 1, 1)
        val second = Coach.next(Area.TECNICA, mapOf(first.id to p))
        assertTrue(second.id != first.id)
        assertEquals(first.startBpm, Coach.suggestedBpm(first, Progress()))
        assertEquals(first.startBpm + 4, Coach.suggestedBpm(first, Progress(best = first.startBpm)))
        // le tonalità ruotano sul circolo delle quinte
        val key = Exercises.byId("c-magg")
        assertEquals(0, Coach.suggestedParam(key, Progress(sessions = 0)))
        assertEquals(7, Coach.suggestedParam(key, Progress(sessions = 1)))
    }

    @Test fun dumpExamples() {
        val dir = java.io.File(System.getProperty("user.dir"), "build/svg").apply { mkdirs() }
        listOf("c-251" to 0, "m-dorico" to 2, "t-perm" to 1).forEach { (id, p) ->
            val s = Exercises.song(Exercises.byId(id), Tunings.standard(4).strings, p, 80)
            java.io.File(dir, "$id.svg").writeText(SvgWriter.write(Engraver.engrave(s, EngraveOptions(1080f, 16f, editing = false))))
        }
    }
}
