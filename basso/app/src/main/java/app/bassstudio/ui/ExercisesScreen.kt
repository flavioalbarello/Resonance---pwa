package app.bassstudio.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bassstudio.audio.Player
import app.bassstudio.core.Area
import app.bassstudio.core.Coach
import app.bassstudio.core.ExerciseDef
import app.bassstudio.core.Exercises
import app.bassstudio.core.Param
import app.bassstudio.core.Progress
import app.bassstudio.core.Song
import app.bassstudio.core.Tunings
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Progressi ed esercizi: nelle preferenze, piccoli e locali. */
object PracticeStore {
    private val ser = MapSerializer(String.serializer(), Progress.serializer())
    fun load(ctx: Context): Map<String, Progress> =
        runCatching { Json.decodeFromString(ser, ctx.getSharedPreferences("p", 0).getString("progress", "{}")!!) }.getOrDefault(emptyMap())
    fun save(ctx: Context, m: Map<String, Progress>) = ctx.getSharedPreferences("p", 0).edit().putString("progress", Json.encodeToString(ser, m)).apply()
    fun tuning(ctx: Context): List<Int> = ctx.getSharedPreferences("p", 0).getString("exTuning", null)
        ?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size in 4..7 } ?: Tunings.standard(4).strings
    fun setTuning(ctx: Context, t: List<Int>) = ctx.getSharedPreferences("p", 0).edit().putString("exTuning", t.joinToString(",")).apply()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisesScreen(progress: Map<String, Progress>, tuning: List<Int>, italian: Boolean, onTuning: (List<Int>) -> Unit, onOpen: (ExerciseDef) -> Unit) {
    var tuningDialog by remember { mutableStateOf(false) }
    var area by remember { mutableStateOf<Area?>(null) }
    val today = Coach.today(progress)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Strumento: ${tuning.size} corde · ${Tunings.describe(tuning, italian)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { tuningDialog = true }) { Text("Cambia") }
            }
            Text("Oggi", style = MaterialTheme.typography.titleLarge)
            Text("Uno per area. Quando arrivi all'obiettivo, si passa al successivo; le tonalità ruotano sul circolo delle quinte.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(today, key = { "oggi-" + it.id }) { d ->
            val p = Coach.progressOf(progress, d.id)
            Panel(Modifier.fillMaxWidth().clickable { onOpen(d) }, accent = true) {
                Column(Modifier.padding(14.dp)) {
                    Text(d.area.label.uppercase() + " · livello ${d.level}", style = MaterialTheme.typography.labelSmall)
                    Text(d.title, style = MaterialTheme.typography.titleMedium)
                    Text("${Exercises.paramLabel(d, Coach.suggestedParam(d, p), italian)} · ${Coach.suggestedBpm(d, p)} BPM (obiettivo ${d.goalBpm})",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Text("Tutti gli esercizi", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(area == null, { area = null }, { Text("Tutti") })
                Area.entries.forEach { a -> FilterChip(area == a, { area = a }, { Text(when (a) { Area.TECNICA -> "Tecnica"; Area.CLASSICA -> "Classica"; Area.MODALE -> "Modale" }) }) }
            }
        }
        Area.entries.filter { area == null || it == area }.forEach { a ->
            item(key = "h-$a") {
                Text("${a.label} — livello ${Coach.level(a, progress)}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            }
            items(Exercises.all.filter { it.area == a }.sortedBy { it.level }, key = { it.id }) { d ->
                val p = Coach.progressOf(progress, d.id)
                Panel(Modifier.fillMaxWidth().clickable { onOpen(d) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.title, style = MaterialTheme.typography.bodyLarge)
                            Text("Liv. ${d.level} · " + when {
                                Coach.done(d, p) -> "obiettivo raggiunto (${p.best} BPM)"
                                p.sessions > 0 -> "migliore ${p.best}/${d.goalBpm} BPM · ${p.sessions} volte"
                                else -> "da iniziare · ${d.startBpm}→${d.goalBpm} BPM"
                            }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (Coach.done(d, p)) "★" else if (p.sessions > 0) "◐" else "○", fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
    if (tuningDialog) {
        var t by remember { mutableStateOf(tuning) }
        AlertDialog(onDismissRequest = { tuningDialog = false }, title = { Text("Strumento per gli esercizi") },
            text = { TuningPicker(t, italian) { t = it } },
            confirmButton = { TextButton(onClick = { tuningDialog = false; onTuning(t) }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { tuningDialog = false }) { Text("Annulla") } })
    }
}

/** Un esercizio da suonare: spiegazione, tonalità, tempo, spartito+tab, riproduzione, «fatto». */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PracticeScreen(def: ExerciseDef, progress: Progress, tuning: List<Int>, italian: Boolean,
                   onDone: (bpm: Int, param: Int) -> Unit, onCopy: (Song) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember { Player(ctx, scope) }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    var param by remember { mutableIntStateOf(Coach.suggestedParam(def, progress)) }
    var bpm by remember { mutableIntStateOf(Coach.suggestedBpm(def, progress)) }
    var playing by remember { mutableStateOf(false) }
    var playIdx by remember { mutableIntStateOf(-1) }
    var loop by remember { mutableStateOf(true) }
    var click by remember { mutableStateOf(true) }
    var view by remember { mutableStateOf(ViewMode.BOTH) }
    var showTheory by remember { mutableStateOf(progress.sessions == 0) }
    val song = remember(param, bpm, tuning) { Exercises.song(def, tuning, param, bpm) }
    val snack = remember { SnackbarHostState() }
    fun stop() { player.stop(); playing = false; playIdx = -1 }
    LaunchedEffect(param, tuning) { stop() }
    BackHandler { stop(); onBack() }

    Scaffold(snackbarHost = { SnackbarHost(snack) }, topBar = {
        TopAppBar(navigationIcon = { TextButton(onClick = { stop(); onBack() }) { Text("←", fontSize = 22.sp) } },
            title = {
                Column {
                    Text(def.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text("${def.area.label} · livello ${def.level} · migliore ${progress.best}/${def.goalBpm} BPM",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            actions = { TextButton(onClick = { showTheory = !showTheory }) { Text(if (showTheory) "Nascondi" else "Teoria") } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (showTheory) Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(def.theory, style = MaterialTheme.typography.bodyMedium)
                    Text("Attenzione a: " + def.focus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // tonalità o posizione
            val options = if (def.param == Param.KEY) app.bassstudio.core.Scales.CIRCLE.toList() else (1..9).toList()
            val suggested = Coach.suggestedParam(def, progress)
            FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { o ->
                    FilterChip(param == o, { param = o }, {
                        Text(Exercises.paramLabel(def, o, italian) + if (o == suggested) " •" else "", fontSize = 12.sp)
                    })
                }
            }
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(ViewMode.TAB to "Tab", ViewMode.BOTH to "Entrambi", ViewMode.STAFF to "Spartito").forEach { (m, l) ->
                    FilterChip(view == m, { view = m }, { Text(l, fontSize = 12.sp) }, modifier = Modifier.padding(end = 4.dp))
                }
            }
            ScoreView(song, Modifier.weight(1f).fillMaxWidth(), view, -1, -1, playIdx, 1f, italian) { }
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Column(Modifier.navigationBarsPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilledTonalButton(shape = Sq, onClick = {
                            if (playing) stop() else {
                                playing = true
                                player.play(song, 0, Prefs.voice(ctx), 1.0, loop, click, onEvent = { playIdx = it }, onEnd = { playing = false; playIdx = -1 })
                            }
                        }) { Text(if (playing) "■ Stop" else "▶ Suona") }
                        OutlinedButton(shape = Sq, onClick = { stop(); bpm = (bpm - 4).coerceAtLeast(30) }, contentPadding = PaddingValues(8.dp)) { Text("−4") }
                        Text("$bpm BPM", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(shape = Sq, onClick = { stop(); bpm = (bpm + 4).coerceAtMost(240) }, contentPadding = PaddingValues(8.dp)) { Text("+4") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(loop, { loop = !loop; stop() }, { Text("↻ Ripeti") })
                        FilterChip(click, { click = !click; stop() }, { Text("Metronomo") })
                        TextButton(onClick = { stop(); onCopy(song) }) { Text("Copia nei brani") }
                    }
                    Button(shape = Sq, onClick = {
                        stop(); onDone(bpm, param)
                        val next = minOf(def.goalBpm, bpm + 4)
                        scope.launch {
                            snack.showSnackbar(if (bpm >= def.goalBpm) "Obiettivo raggiunto: domani si passa al prossimo esercizio" else "Segnato. La prossima volta: $next BPM")
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("✓ Fatto pulito a $bpm BPM") }
                }
            }
        }
    }
}
