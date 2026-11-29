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
import app.bassstudio.data.Backup
import app.bassstudio.data.SongStore
import app.bassstudio.data.WifiSync
import app.bassstudio.core.SyncState
import app.bassstudio.ui.SyncDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
    private lateinit var store: SongStore

    /** Le preferenze che fanno parte della «memoria» e viaggiano con l'archivio. */
    private fun prefsSnapshot(): Map<String, String> = getSharedPreferences("p", 0).all
        .filterKeys { it in setOf("italian", "voice", "exTuning") }.mapValues { it.value.toString() }

    private fun writeArchive(out: java.io.OutputStream) =
        Backup.write(this, out, store.list(), PracticeStore.load(this), Prefs.folders(this), prefsSnapshot())

    /** Copia automatica in Documenti/BassStudio: all'uscita da un brano e quando l'app va in secondo piano. */
    private fun autoBackup() {
        io.launch { runCatching { Backup.autoSave(this@MainActivity, ::writeArchive) }.getOrNull()?.let {
            getSharedPreferences("p", 0).edit().putLong("lastBackup", System.currentTimeMillis()).apply()
        } }
    }

    private var reload by mutableStateOf(0)

    fun syncState() = SyncState(
        songs = store.list(), progress = PracticeStore.load(this), folders = Prefs.folders(this),
        deletedSongs = Prefs.tombs(this, "deletedSongs"), deletedFolders = Prefs.tombs(this, "deletedFolders"),
        audio = java.io.File(filesDir, "audio").list()?.filter { !it.endsWith(".part") }?.toSet() ?: emptySet(),
    )

    /** Lo stato unito diventa lo stato di questo dispositivo. */
    @Synchronized fun applySync(m: SyncState) {
        val audioDir = java.io.File(filesDir, "audio")
        val local = store.list().associateBy { it.id }
        m.songs.forEach { s ->
            val fixed = if (s.source.startsWith("file:")) s.copy(source = Uri.fromFile(java.io.File(audioDir, s.source.substringAfterLast('/'))).toString()) else s
            if (local[s.id] != fixed) store.saveKeepingTime(fixed)
        }
        local.keys.filter { id -> m.songs.none { it.id == id } }.forEach(store::delete)
        PracticeStore.save(this, m.progress)
        Prefs.setFolders(this, m.folders)
        Prefs.setTombs(this, "deletedSongs", m.deletedSongs)
        Prefs.setTombs(this, "deletedFolders", m.deletedFolders)
        runOnUiThread { reload++ }
    }

    override fun onStop() { super.onStop(); pendingSave?.let { runBlocking { it.join() } }; autoBackup() }

    /** Ripristino: i brani dell'archivio si aggiungono (o aggiornano) a quelli presenti, i progressi si uniscono. */
    private fun restore(uri: Uri): String {
        val m = contentResolver.openInputStream(uri)!!.use { Backup.read(this, it) }
        m.songs.forEach { store.saveKeepingTime(it) }
        val cur = PracticeStore.load(this)
        val merged = (cur.keys + m.progress.keys).associateWith { k ->
            val a = cur[k]; val b = m.progress[k]
            if (a == null) b!! else if (b == null) a else a.copy(best = maxOf(a.best, b.best), sessions = maxOf(a.sessions, b.sessions), lastDay = maxOf(a.lastDay, b.lastDay))
        }
        PracticeStore.save(this, merged)
        Prefs.setFolders(this, Prefs.folders(this) + m.folders)
        getSharedPreferences("p", 0).edit().apply {
            m.prefs["italian"]?.let { putBoolean("italian", it.toBoolean()) }
            m.prefs["voice"]?.let { putString("voice", it) }
            m.prefs["exTuning"]?.let { putString("exTuning", it) }
        }.apply()
        return "Ripristinati ${m.songs.size} brani e ${m.progress.size} esercizi"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        store = SongStore(this)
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
                var syncOpen by remember { mutableStateOf(false) }
                androidx.compose.runtime.LaunchedEffect(reload) {
                    if (reload > 0) { songs = store.list(); progress = PracticeStore.load(this@MainActivity); folders = Prefs.folders(this@MainActivity) }
                }
                if (syncOpen) SyncDialog(onStart = { log -> WifiSync(this, ::syncState, ::applySync, log) }, onClose = { syncOpen = false; autoBackup() })
                shared?.let { u -> shared = null; screen = Screen.Transcribe(u) }
                var notice by remember { mutableStateOf<String?>(null) }
                val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u ->
                    if (u != null) notice = runCatching { contentResolver.openOutputStream(u)!!.use(::writeArchive); "Archivio salvato" }
                        .getOrElse { "Salvataggio non riuscito: ${it.message}" }
                }
                val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
                    if (u != null) {
                        notice = runCatching { restore(u) }.getOrElse { "Ripristino non riuscito: ${it.message}" }
                        songs = store.list(); progress = PracticeStore.load(this); folders = Prefs.folders(this)
                        italian = Prefs.italian(this); exTuning = PracticeStore.tuning(this)
                    }
                }
                notice?.let { n -> AlertDialog(onDismissRequest = { notice = null }, text = { Text(n) },
                    confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } }) }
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
                        onDelete = {
                            store.delete(it.id); songs = store.list()
                            Prefs.setTombs(this, "deletedSongs", Prefs.tombs(this, "deletedSongs") + (it.id to System.currentTimeMillis()))
                        },
                        onDuplicate = { store.duplicate(it); songs = store.list() },
                        folders = folders,
                        onMove = { song, f -> store.save(song.copy(folder = f)); songs = store.list() },
                        onFolders = { new ->
                            val gone = folders - new
                            if (gone.isNotEmpty()) Prefs.setTombs(this, "deletedFolders", Prefs.tombs(this, "deletedFolders") + gone.associateWith { System.currentTimeMillis() })
                            folders = new; Prefs.setFolders(this, new)
                        },
                        onSync = { syncOpen = true },
                        folder = folder, onFolder = { folder = it },
                        onExport = { exportLauncher.launch(Backup.NAME) },
                        onImport = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                        lastBackup = getSharedPreferences("p", 0).getLong("lastBackup", 0),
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
                            autoBackup()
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
