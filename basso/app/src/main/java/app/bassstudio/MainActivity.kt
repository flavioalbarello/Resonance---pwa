package app.bassstudio

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.bassstudio.core.Song
import app.bassstudio.data.SongStore
import app.bassstudio.core.Coach
import app.bassstudio.core.Exercises
import app.bassstudio.ui.BassTheme
import app.bassstudio.ui.ExercisesScreen
import app.bassstudio.ui.HomeTabs
import app.bassstudio.ui.PracticeScreen
import app.bassstudio.ui.PracticeStore
import app.bassstudio.ui.EditorScreen
import app.bassstudio.ui.LibraryScreen
import app.bassstudio.ui.Prefs
import app.bassstudio.ui.TranscribeScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

sealed interface Screen {
    data object Library : Screen
    data object Exercises : Screen
    data class Practice(val id: String) : Screen
    data class Editor(val song: Song) : Screen
    data class Transcribe(val uri: Uri?) : Screen
}

class MainActivity : ComponentActivity() {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingSave: Job? = null
    private var shared by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = SongStore(this)
        shared = sharedAudio(intent)
        setContent {
            BassTheme {
                var italian by remember { mutableStateOf(Prefs.italian(this)) }
                var songs by remember { mutableStateOf(store.list()) }
                var screen by remember { mutableStateOf<Screen>(Screen.Library) }
                var progress by remember { mutableStateOf(PracticeStore.load(this)) }
                var exTuning by remember { mutableStateOf(PracticeStore.tuning(this)) }
                var folders by remember { mutableStateOf(Prefs.folders(this)) }
                var folder by remember { mutableStateOf("") }
                shared?.let { u -> shared = null; screen = Screen.Transcribe(u) }
                when (val s = screen) {
                    Screen.Library, Screen.Exercises -> HomeTabs(screen == Screen.Exercises, { screen = if (it) Screen.Exercises else Screen.Library }, {
                        ExercisesScreen(progress, exTuning, italian, onTuning = { exTuning = it; PracticeStore.setTuning(this, it) },
                            onOpen = { screen = Screen.Practice(it.id) })
                    }) { LibraryScreen(
                        songs, italian, onItalian = { italian = it; Prefs.setItalian(this, it) },
                        onOpen = { screen = Screen.Editor(it) },
                        onCreate = { p, f ->
                            val song = store.save(Song(id = "", title = p.title, tuning = p.tuning, bpm = p.bpm, beats = p.beats, beatUnit = p.beatUnit, keyFifths = p.key, folder = f))
                            songs = store.list(); screen = Screen.Editor(song)
                        },
                        onImported = { song -> val saved = store.save(song); songs = store.list(); screen = Screen.Editor(saved) },
                        onTranscribe = { screen = Screen.Transcribe(null) },
                        onDelete = { store.delete(it.id); songs = store.list() },
                        onDuplicate = { store.duplicate(it); songs = store.list() },
                        folders = folders,
                        onMove = { song, f -> store.save(song.copy(folder = f)); songs = store.list() },
                        onFolders = { folders = it; Prefs.setFolders(this, it) },
                        folder = folder, onFolder = { folder = it },
                    ) }
                    is Screen.Practice -> {
                        val def = Exercises.byId(s.id)
                        PracticeScreen(def, Coach.progressOf(progress, def.id), exTuning, italian,
                            onDone = { bpm, param ->
                                progress = progress + (def.id to Coach.record(Coach.progressOf(progress, def.id), bpm, param, System.currentTimeMillis()))
                                PracticeStore.save(this, progress)
                            },
                            onCopy = { song -> val saved = store.save(song.copy(folder = folder)); songs = store.list(); screen = Screen.Editor(saved) },
                            onBack = { screen = Screen.Exercises })
                    }
                    is Screen.Editor -> EditorScreen(s.song, italian,
                        onSave = { song ->
                            // un attimo di ritardo: una raffica di tocchi è una scrittura sola
                            pendingSave?.cancel()
                            pendingSave = io.launch { delay(400); store.save(song) }
                        },
                        onBack = {
                            pendingSave?.let { runBlocking { it.join() } }
                            songs = store.list(); screen = Screen.Library
                        })
                    is Screen.Transcribe -> TranscribeScreen(s.uri, italian,
                        onDone = { song -> val saved = store.save(song.copy(folder = folder)); songs = store.list(); screen = Screen.Editor(saved) },
                        onBack = { screen = Screen.Library })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        sharedAudio(intent)?.let { shared = it }
    }

    /** Audio condiviso da un'altra app (es. Moises → Condividi → Bass Studio). */
    private fun sharedAudio(i: Intent?): Uri? {
        if (i?.action != Intent.ACTION_SEND) return null
        return if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
    }
}
