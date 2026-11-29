package app.bassstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bassstudio.audio.Player
import app.bassstudio.core.AsciiTab
import app.bassstudio.core.Durations
import app.bassstudio.core.Fretting
import app.bassstudio.core.MusicXml
import app.bassstudio.core.Pitch
import app.bassstudio.core.Song
import app.bassstudio.core.Speller
import app.bassstudio.core.Tunings
import app.bassstudio.core.Voice
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(initial: Song, italian: Boolean, onSave: (Song) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = remember(initial.id) { EditorState(initial, onSave) }
    val player = remember { Player(ctx, scope) }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    var isPlaying by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    var loop by remember { mutableStateOf(false) }
    var click by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var voice by remember { mutableStateOf(Prefs.voice(ctx)) }
    var panelOpen by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var propsDialog by remember { mutableStateOf(false) }
    var tuningDialog by remember { mutableStateOf(false) }
    var transposeDialog by remember { mutableStateOf(false) }
    var refretDialog by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(st.message) { st.message?.let { snack.showSnackbar(it); st.message = null } }
    BackHandler { player.stop(); onBack() }

    fun stopAll() { player.stop(); isPlaying = false; st.playing = -1 }
    fun playSynth() {
        val from = if (st.selected < st.song.events.size) st.selected else 0
        isPlaying = true; panelOpen = false
        player.play(st.song, from, voice, speed.toDouble(), loop, click, onEvent = { st.playing = it }, onEnd = { isPlaying = false; st.playing = -1 })
    }
    fun playOriginal() {
        val from = if (st.selected < st.song.events.size) st.selected else 0
        isPlaying = true; panelOpen = false
        player.playOriginal(st.song, speed, player.startSecOf(st.song, from), onEvent = { st.playing = it }, onEnd = { isPlaying = false; st.playing = -1 })
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { TextButton(onClick = { stopAll(); onBack() }) { Text("←", fontSize = 22.sp) } },
                title = {
                    Column {
                        Text(st.song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text("${Tunings.describe(st.song.tuning, italian)} · ${st.song.bpm} BPM · ${st.song.beats}/${st.song.beatUnit} · ${Speller.keyName(st.song.keyFifths, italian)}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                },
                actions = {
                    TextButton(onClick = st::undo, enabled = st.canUndo) { Text("↶", fontSize = 20.sp) }
                    TextButton(onClick = st::redo, enabled = st.canRedo) { Text("↷", fontSize = 20.sp) }
                    Box {
                        TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 20.sp) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Titolo, tempo, tonalità") }, onClick = { menu = false; propsDialog = true })
                            DropdownMenuItem(text = { Text("Accordatura e corde") }, onClick = { menu = false; tuningDialog = true })
                            DropdownMenuItem(text = { Text("Trasporta") }, onClick = { menu = false; transposeDialog = true })
                            DropdownMenuItem(text = { Text("Spartito → tab: ricalcola diteggiatura") }, onClick = { menu = false; refretDialog = true })
                            DropdownMenuItem(text = { Text("Battute: sposta le note di 1/16 a sinistra") }, onClick = { st.shiftBars(-1) })
                            DropdownMenuItem(text = { Text("Battute: sposta le note di 1/16 a destra") }, onClick = { st.shiftBars(1) })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Esporta tab di testo") }, onClick = { menu = false; shareText(ctx, st.song.title, AsciiTab.export(st.song)) })
                            DropdownMenuItem(text = { Text("Esporta MusicXML (MuseScore, Guitar Pro)") }, onClick = {
                                menu = false; shareFile(ctx, st.song.title + ".musicxml", "application/vnd.recordare.musicxml+xml", MusicXml.export(st.song))
                            })
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    listOf(ViewMode.TAB to "Tab", ViewMode.BOTH to "Entrambi", ViewMode.STAFF to "Spartito").forEachIndexed { i, (m, l) ->
                        SegmentedButton(selected = st.viewMode == m, onClick = {
                            st.viewMode = m
                            st.keypad = when (m) { ViewMode.TAB -> KeypadMode.FRETS; ViewMode.STAFF -> KeypadMode.NOTES; else -> st.keypad }
                        }, shape = SegmentedButtonDefaults.itemShape(i, 3, Sq)) { Text(l, fontSize = 13.sp) }
                    }
                }
                TextButton(onClick = { zoom = (zoom - 0.15f).coerceAtLeast(0.6f) }) { Text("A−") }
                TextButton(onClick = { zoom = (zoom + 0.15f).coerceAtMost(2f) }) { Text("A+") }
            }
            ScoreView(
                st.song, Modifier.weight(1f).fillMaxWidth(), st.viewMode, st.selected, st.selString, st.playing, zoom, italian,
            ) { h ->
                if (isPlaying) return@ScoreView
                when {
                    h.string != null -> st.tabTap(h.eventIndex, h.string)
                    h.staffDiatonic != null -> st.staffTap(h.eventIndex, h.staffDiatonic)
                    else -> st.select(h.eventIndex)
                }
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Transport(isPlaying, speed, loop, click, st.song.source.isNotEmpty(), voice, panelOpen,
                        onPlay = { if (isPlaying) stopAll() else playSynth() },
                        onOriginal = { if (isPlaying) stopAll() else playOriginal() },
                        onSpeed = { speed = it }, onLoop = { loop = !loop }, onClick = { click = !click },
                        onVoice = { voice = it; Prefs.setVoice(ctx, it); stopAll() },
                        onPanel = { panelOpen = !panelOpen })
                    if (panelOpen) {
                    InfoLine(st, italian)
                    DurationRow(st)
                    if (st.viewMode == ViewMode.BOTH) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(st.keypad == KeypadMode.FRETS, { st.keypad = KeypadMode.FRETS }, { Text("Tasti") })
                        FilterChip(st.keypad == KeypadMode.NOTES, { st.keypad = KeypadMode.NOTES }, { Text("Note") })
                    }
                    if (st.keypad == KeypadMode.FRETS) FretPad(st, italian) else NotePad(st, italian)
                    }
                }
            }
        }
    }

    if (propsDialog) SongPropsDialog("Brano", SongProps(st.song.title, st.song.tuning, st.song.bpm, st.song.beats, st.song.beatUnit, st.song.keyFifths), italian, false,
        onDismiss = { propsDialog = false }) { p ->
        propsDialog = false
        st.update { it.copy(title = p.title, bpm = p.bpm, beats = p.beats, beatUnit = p.beatUnit, keyFifths = p.key) }
    }
    if (tuningDialog) TuningDialog(st.song.tuning, italian, onDismiss = { tuningDialog = false }) { t, keepPitches ->
        tuningDialog = false
        st.update { Fretting.retune(it, t, keepPitches) }
        st.selString = st.selString.coerceIn(0, t.size - 1)
        val lost = st.song.events.count { it.note != null && !it.note.placed }
        if (lost > 0) st.message = "$lost note fuori dall'estensione (in rosso)"
    }
    if (transposeDialog) TransposeDialog(onDismiss = { transposeDialog = false }) { n -> transposeDialog = false; st.update { Fretting.transpose(it, n) } }
    if (refretDialog) {
        var avoidOpen by remember { mutableStateOf(false) }
        var low by remember { mutableStateOf(true) }
        AlertDialog(onDismissRequest = { refretDialog = false }, title = { Text("Ricalcola la tablatura") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sceglie corda e tasto di ogni nota per muovere il meno possibile la mano. Le posizioni scelte a mano vengono sostituite.")
                    FilterChip(avoidOpen, { avoidOpen = !avoidOpen }, { Text("Evita le corde vuote") })
                    FilterChip(low, { low = !low }, { Text("Preferisci le posizioni basse") })
                }
            },
            confirmButton = { TextButton(onClick = { refretDialog = false; st.reassignAll(avoidOpen, low) }) { Text("Ricalcola") } },
            dismissButton = { TextButton(onClick = { refretDialog = false }) { Text("Annulla") } })
    }
}

@Composable
private fun Transport(playing: Boolean, speed: Float, loop: Boolean, click: Boolean, hasOriginal: Boolean, voice: Voice, panelOpen: Boolean,
                      onPlay: () -> Unit, onOriginal: () -> Unit, onSpeed: (Float) -> Unit, onLoop: () -> Unit, onClick: () -> Unit,
                      onVoice: (Voice) -> Unit, onPanel: () -> Unit) {
    var voiceMenu by remember { mutableStateOf(false) }
    // scorre in orizzontale: sui telefoni stretti nessun pulsante esce dallo schermo
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(shape = Sq, onClick = onPanel, contentPadding = PaddingValues(horizontal = 10.dp)) { Text(if (panelOpen) "▾ Chiudi" else "✎ Scrivi") }
        FilledTonalButton(shape = Sq, onClick = onPlay, contentPadding = PaddingValues(horizontal = 12.dp)) { Text(if (playing) "■ Stop" else "▶ Suona") }
        if (hasOriginal) OutlinedButton(shape = Sq, onClick = onOriginal, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Originale") }
        TextButton(onClick = { onSpeed((speed - 0.1f).coerceAtLeast(0.3f)) }, contentPadding = PaddingValues(4.dp)) { Text("−") }
        Text("${(speed * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = { onSpeed((speed + 0.1f).coerceAtMost(1.5f)) }, contentPadding = PaddingValues(4.dp)) { Text("+") }
        FilterChip(loop, onLoop, { Text("↻") })
        FilterChip(click, onClick, { Text("Click") })
        Box {
            FilterChip(false, { voiceMenu = true }, { Text("♪ " + voice.label.substringBefore(" (")) })
            DropdownMenu(expanded = voiceMenu, onDismissRequest = { voiceMenu = false }) {
                Voice.entries.forEach { v -> DropdownMenuItem(text = { Text((if (v == voice) "✓ " else "") + v.label) }, onClick = { voiceMenu = false; onVoice(v) }) }
            }
        }
    }
}

@Composable
private fun InfoLine(st: EditorState, italian: Boolean) {
    val e = st.selectedEvent
    val txt = when {
        e == null -> "Fine del brano: scrivi per aggiungere · corda ${Pitch.name(st.song.tuning[st.selString], 0, italian, false)}"
        e.note == null -> "Pausa · ${Durations.label(e.dur)}"
        else -> {
            val n = e.note
            val pos = if (n.placed) "corda ${Pitch.name(st.song.tuning[n.string], 0, italian, false)}, tasto ${n.fret}" else "fuori dall'estensione"
            "${Pitch.name(n.midi, st.song.keyFifths, italian)} · $pos · ${Durations.label(e.dur)}"
        }
    }
    Text(txt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun RowScope.Key(label: String, onClick: () -> Unit, selected: Boolean = false, music: Boolean = false, enabled: Boolean = true, weight: Float = 1f, dy: Float = 0f, tag: String? = null) {
    val mod = Modifier.weight(weight).height(44.dp).let { m -> if (tag != null) m.testTag(tag).semantics { contentDescription = tag } else m }
    val content: @Composable () -> Unit = {
        if (music) MusicGlyph(label, Modifier.fillMaxSize(), 5f, dy)
        else Text(label, fontSize = 16.sp, maxLines = 1)
    }
    if (selected) FilledTonalButton(shape = Sq, onClick = onClick, modifier = mod, contentPadding = PaddingValues(0.dp), enabled = enabled) { content() }
    else OutlinedButton(shape = Sq, onClick = onClick, modifier = mod, contentPadding = PaddingValues(0.dp), enabled = enabled) { content() }
}

@Composable
private fun DurationRow(st: EditorState) {
    // simboli SMuFL: semibreve, minima, semiminima, croma, semicroma; punto; pausa
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        listOf(16 to "", 8 to "", 4 to "", 2 to "", 1 to "").forEach { (d, g) ->
            Key(g, { st.setDuration(d) }, selected = st.curDur == d, music = true, tag = Durations.label(d), dy = if (d == 16) 0.15f else 0.9f)
        }
        Key("", st::toggleDot, selected = st.dotted, music = true, weight = 0.7f, tag = "punto", dy = 0.1f)
        Key("", st::rest, music = true, weight = 0.8f, tag = "pausa")
    }
}

@Composable
private fun EditRow(st: EditorState) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        Key("◀", { st.move(-1) })
        Key("▶", { st.move(1) })
        Key("Ins", st::insert)
        Key("⌫", st::delete)
    }
}

@Composable
private fun FretPad(st: EditorState, italian: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // corde: la più acuta in alto, come nella tab
        Column(Modifier.width(64.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (s in st.song.tuning.indices.reversed()) {
                val sel = st.selString == s
                val label = Pitch.name(st.song.tuning[s], 0, italian, false)
                val h = if (st.song.tuning.size > 5) 22.dp else 28.dp
                if (sel) FilledTonalButton(shape = Sq, onClick = { st.selString = s }, modifier = Modifier.fillMaxWidth().height(h), contentPadding = PaddingValues(0.dp)) { Text(label, fontSize = 12.sp) }
                else OutlinedButton(shape = Sq, onClick = { st.selString = s }, modifier = Modifier.fillMaxWidth().height(h), contentPadding = PaddingValues(0.dp)) { Text(label, fontSize = 12.sp) }
            }
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { for (d in 0..4) Key("$d", { st.digit(d) }) }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 3.dp)) { for (d in 5..9) Key("$d", { st.digit(d) }) }
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 3.dp)) {
                Key("corda ↑", { st.noteToOtherString(1) })
                Key("corda ↓", { st.noteToOtherString(-1) })
            }
            EditRow(st)
        }
    }
}

@Composable
private fun NotePad(st: EditorState, italian: Boolean) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (step in 0..6) Key(Pitch.stepName(step, italian), { st.noteName(step) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.padding(top = 3.dp)) {
            Key("♭ −½", { st.semitone(-1) })
            Key("♯ +½", { st.semitone(1) })
            Key("8va ↓", { st.octaveShift = -1 }, selected = st.octaveShift < 0)
            Key("8va ↑", { st.octaveShift = 1 }, selected = st.octaveShift > 0)
        }
        Text("Tocca due volte una nota sul pentagramma per spostarla dove tocchi.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(2.dp))
        EditRow(st)
    }
}

@Composable
private fun TuningDialog(current: List<Int>, italian: Boolean, onDismiss: () -> Unit, onOk: (List<Int>, Boolean) -> Unit) {
    var t by remember { mutableStateOf(current) }
    var keep by remember { mutableStateOf(true) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Accordatura") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TuningPicker(t, italian) { t = it }
                Text("Cosa resta uguale?", style = MaterialTheme.typography.labelLarge)
                FilterChip(keep, { keep = true }, { Text("Le note (ricalcola la tab)") })
                FilterChip(!keep, { keep = false }, { Text("I tasti (cambiano le note)") })
            }
        },
        confirmButton = { TextButton(onClick = { onOk(t, keep) }) { Text("Applica") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })
}

@Composable
private fun TransposeDialog(onDismiss: () -> Unit, onOk: (Int) -> Unit) {
    var n by remember { mutableIntStateOf(0) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Trasporta") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { n-- }) { Text("−", fontSize = 22.sp) }
                Text("${if (n > 0) "+" else ""}$n semitoni", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { n++ }) { Text("+", fontSize = 22.sp) }
            }
        },
        confirmButton = { TextButton(onClick = { onOk(n) }, enabled = n != 0) { Text("Trasporta") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } })
}
