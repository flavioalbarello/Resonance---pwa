package app.bassstudio.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.bassstudio.core.Event
import app.bassstudio.core.Fretting
import app.bassstudio.core.Note
import app.bassstudio.core.Song
import app.bassstudio.core.Tunings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Le schermate si disegnano davvero e restano come immagini da guardare (build/schermate). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File("build/schermate").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val demo = Fretting.assign(Song("d", "Giro in Mi", Tunings.standard(4).strings, bpm = 96, events =
        listOf(28 to 2, 28 to 2, 31 to 2, 33 to 2, 35 to 4, 36 to 2, 35 to 2, 33 to 4, 31 to 2, 28 to 2, 26 to 8)
            .map { (m, d) -> Event(d, Note(m)) }))

    @Test fun editorWritesNotesFromKeypad() {
        var saved: Song? = null
        val start = demo.copy(events = emptyList())
        rule.setContent { BassTheme { EditorScreen(start, italian = true, onSave = { saved = it }, onBack = {}) } }
        shot("01-editor-vuoto")
        // corda di La, tasti 3 e 5, poi una pausa
        rule.onNodeWithText("La").performClick()
        rule.onNodeWithText("3").performClick()
        rule.onNodeWithText("5").performClick()
        rule.onNodeWithTag("pausa").performClick()
        shot("02-editor-tre-eventi")
        val s = saved!!
        assertEquals(3, s.events.size)
        assertEquals(36, s.events[0].note!!.midi) // La + 3 = Do2
        assertEquals(38, s.events[1].note!!.midi)
        assertEquals(null, s.events[2].note)
    }

    @Test fun editorShowsSongAndNotePad() {
        rule.setContent { BassTheme { EditorScreen(demo, italian = true, onSave = {}, onBack = {}) } }
        shot("03-editor-brano")
        rule.onNodeWithText("Spartito").performClick()
        shot("04-editor-spartito-note")
        rule.onNodeWithText("Tab").performClick()
        shot("05-editor-solo-tab")
    }

    @Test fun library() {
        rule.setContent { BassTheme { LibraryScreen(listOf(demo.copy(modified = 1_764_000_000_000), demo.copy(id = "e", title = "Cerco", folder = "Band")), true, {}, {}, { _, _ -> }, {}, {}, {}, {}, folders = setOf("Lezioni")) } }
        shot("06-libreria")
    }

    @Test fun transcribe() {
        rule.setContent { BassTheme { TranscribeScreen(null, true, {}, {}) } }
        shot("08-trascrivi")
    }

    @Test fun exercises() {
        val prog = mapOf("t-crom" to app.bassstudio.core.Progress(best = 120, sessions = 5), "c-magg" to app.bassstudio.core.Progress(best = 72, sessions = 3))
        rule.setContent { BassTheme { HomeTabs(true, {}, { ExercisesScreen(prog, Tunings.standard(5).strings, true, {}, {}) }) {} } }
        shot("09-esercizi")
    }

    @Test fun practice() {
        val d = app.bassstudio.core.Exercises.byId("m-dorico")
        rule.setContent { BassTheme { PracticeScreen(d, app.bassstudio.core.Progress(), Tunings.standard(4).strings, true, { _, _ -> }, {}, {}) } }
        shot("10-esercizio-dorico")
    }

    @Test @Config(qualifiers = "+night") fun darkTheme() {
        rule.setContent { BassTheme { EditorScreen(demo, italian = true, onSave = {}, onBack = {}) } }
        shot("11-editor-scuro")
    }

    @Test @Config(qualifiers = "+night") fun darkExercises() {
        rule.setContent { BassTheme { HomeTabs(true, {}, { ExercisesScreen(emptyMap(), Tunings.standard(6).strings, true, {}, {}) }) {} } }
        shot("12-esercizi-scuro")
    }
}
