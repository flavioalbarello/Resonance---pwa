package app.bassstudio.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EngraverTest {
    private fun demo(tuning: List<Int> = Tunings.standard(4).strings, key: Int = 0): Song {
        val notes = listOf(28 to 2, 28 to 2, 31 to 2, 33 to 2, 35 to 4, 36 to 1, 35 to 1, 33 to 2,
            40 to 3, 38 to 1, 36 to 4, 33 to 8, 34 to 6, 23 to 2, 45 to 16, 26 to 4)
        val ev = notes.map { (m, d) -> Event(d, Note(m)) }.toMutableList()
        ev.add(5, Event(2, null))
        return Fretting.assign(Song("t", "Prova", tuning, keyFifths = key, events = ev))
    }

    private fun dump(name: String, s: Song, o: EngraveOptions) {
        val dir = File(System.getProperty("user.dir"), "build/svg").apply { mkdirs() }
        File(dir, "$name.svg").writeText(SvgWriter.write(Engraver.engrave(s, o)))
    }

    @Test fun rendersBothStaves() {
        val s = demo()
        val e = Engraver.engrave(s, EngraveOptions(width = 1080f, sp = 16f, selected = 3, selString = 1))
        assertTrue(e.prims.isNotEmpty())
        assertTrue(e.systems.size >= 2)
        dump("both", s, EngraveOptions(width = 1080f, sp = 16f, selected = 3, selString = 1))
        dump("tabonly", s, EngraveOptions(width = 1080f, sp = 16f, showStaff = false))
        dump("staff7", Fretting.assign(demo(Tunings.standard(7).strings, key = -3)), EngraveOptions(width = 1080f, sp = 16f, showTab = true))
    }

    @Test fun hitFindsEvent() {
        val s = demo()
        val e = Engraver.engrave(s, EngraveOptions(width = 1080f, sp = 16f))
        val h = e.hits.first { it.eventIndex == 2 }
        val g = e.systems[h.system]
        val r = e.hit((h.x0 + h.x1) / 2, g.tabTop)!!
        assertEquals(2, r.eventIndex)
        assertEquals(3, r.string) // riga in alto = corda più acuta
    }
}
