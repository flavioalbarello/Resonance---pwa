package app.bassstudio.ui

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bassstudio.audio.AudioDecoder
import app.bassstudio.core.Fretting
import app.bassstudio.core.Pitch
import app.bassstudio.core.Song
import app.bassstudio.core.Transcriber
import app.bassstudio.core.Tunings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Audio di basso isolato (es. separato con Moises) → brano. Passi: scegli il file, imposta lo
 * strumento, analisi, controllo di tempo e griglia, crea il brano.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranscribeScreen(sharedUri: Uri?, italian: Boolean, onDone: (Song) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf(sharedUri) }
    var fileName by remember { mutableStateOf("") }
    var tuning by remember { mutableStateOf(Tunings.standard(4).strings) }
    var beats by remember { mutableIntStateOf(4) }
    var autoBpm by remember { mutableStateOf(true) }
    var manualBpm by remember { mutableFloatStateOf(100f) }
    var sensitivity by remember { mutableFloatStateOf(0.5f) }
    var restSens by remember { mutableFloatStateOf(0.5f) }
    var autoBars by remember { mutableStateOf(true) }
    var phase by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Transcriber.Result?>(null) }
    var bpm by remember { mutableDoubleStateOf(100.0) }
    var shift by remember { mutableIntStateOf(0) }
    var localUri by remember { mutableStateOf<Uri?>(null) }
    BackHandler(onBack = onBack)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            uri = u; result = null; error = null
        }
    }
    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        fileName = runCatching {
            ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: u.lastPathSegment ?: "audio"
    }

    fun run() {
        val u = uri ?: return
        busy = true; error = null; result = null
        scope.launch {
            try {
                phase = "Lettura del file"; progress = 0f
                // copia nell'app: l'originale resta ascoltabile anche quando il permesso sul file scade
                val local = withContext(Dispatchers.IO) {
                    val dir = java.io.File(ctx.filesDir, "audio").apply { mkdirs() }
                    val f = java.io.File(dir, java.util.UUID.randomUUID().toString() + "." + fileName.substringAfterLast('.', "audio"))
                    ctx.contentResolver.openInputStream(u)!!.use { inp -> f.outputStream().use { inp.copyTo(it) } }
                    Uri.fromFile(f)
                }
                localUri = local
                val dec = withContext(Dispatchers.IO) { AudioDecoder.decode(ctx, local) { progress = it } }
                phase = "Riconoscimento delle note"; progress = 0f
                val st = Transcriber.Settings(
                    lowestMidi = tuning.first() - 1, highestMidi = tuning.last() + 24,
                    threshold = 0.10 + sensitivity * 0.12, silenceDb = -30.0 - sensitivity * 20,
                    release = 0.08 + restSens * 0.24,
                )
                val r = withContext(Dispatchers.Default) {
                    Transcriber.transcribe(dec.samples, dec.sampleRate, st, if (autoBpm) null else manualBpm.toDouble()) { progress = it }
                }
                if (r.notes.isEmpty()) error = "Nessuna nota riconosciuta. Il file contiene solo il basso? Prova ad alzare la sensibilità."
                result = r; bpm = r.bpm; shift = 0
            } catch (t: Throwable) {
                error = "Non riesco a leggere il file: ${t.message}"
            } finally { busy = false }
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Trascrivi da audio") }, navigationIcon = { TextButton(onClick = onBack) { Text("←", fontSize = 22.sp) } })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Serve la traccia del solo basso (es. separata con Moises). Una nota per volta: gli accordi non vengono riconosciuti.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(shape = Sq, onClick = { picker.launch(arrayOf("audio/*")) }, enabled = !busy) { Text(if (uri == null) "Scegli file audio" else "Cambia file") }
                if (uri != null) Text(fileName, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            }
            Panel { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TuningPicker(tuning, italian) { tuning = it }
                Text("Battute", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4, 3, 2, 6).forEach { b -> FilterChip(beats == b, { beats = b }, { Text(if (b == 6) "6/8" else "$b/4") }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(autoBpm, { autoBpm = !autoBpm }, { Text("Tempo automatico") })
                    if (!autoBpm) {
                        TextButton(onClick = { manualBpm = (manualBpm - 1).coerceAtLeast(40f) }) { Text("−") }
                        Text("${manualBpm.roundToInt()} BPM")
                        TextButton(onClick = { manualBpm = (manualBpm + 1).coerceAtMost(240f) }) { Text("+") }
                    }
                }
                Text("Sensibilità: ${(sensitivity * 100).roundToInt()}% (più alta = prende anche le note deboli e ghost)", style = MaterialTheme.typography.labelMedium)
                Slider(sensitivity, { sensitivity = it })
                Text("Pause: ${(restSens * 100).roundToInt()}% (più alta = ogni nota staccata diventa nota + pausa; più bassa = legato)", style = MaterialTheme.typography.labelMedium)
                Slider(restSens, { restSens = it })
            } }
            Button(shape = Sq, onClick = ::run, enabled = uri != null && !busy, modifier = Modifier.fillMaxWidth()) { Text("Analizza") }
            if (busy) {
                Text(phase, style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            result?.takeIf { it.notes.isNotEmpty() }?.let { r ->
                val q = 60.0 / bpm / 4
                val measureTicks = if (beats == 6) 12 else beats * 4
                val grid = Transcriber.gridOffset(r.notes, bpm)
                val auto = if (autoBars) Transcriber.downbeatShift(r.notes, bpm, grid, measureTicks) else 0
                val offset = grid - auto * q + shift * q
                Panel { Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${r.notes.size} note riconosciute", style = MaterialTheme.typography.titleMedium)
                    PitchStrip(r, tuning)
                    Text("Tempo: ${"%.1f".format(bpm)} BPM", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(shape = Sq, onClick = { bpm /= 2 }) { Text("÷2") }
                        OutlinedButton(shape = Sq, onClick = { bpm -= 1 }) { Text("−1") }
                        OutlinedButton(shape = Sq, onClick = { bpm += 1 }) { Text("+1") }
                        OutlinedButton(shape = Sq, onClick = { bpm *= 2 }) { Text("×2") }
                    }
                    FilterChip(autoBars, { autoBars = !autoBars; shift = 0 }, { Text("Trova da solo dove cominciano le battute (sperimentale)") })
                    Text(if (autoBars) "Il brano parte ${auto} sedicesimi prima del primo movimento" + (if (shift != 0) " · correzione a mano ${if (shift > 0) "+" else ""}$shift" else "")
                        else "Prima nota sul primo movimento" + (if (shift != 0) " · correzione ${if (shift > 0) "+" else ""}$shift sedicesimi" else ""),
                        style = MaterialTheme.typography.labelLarge)
                    Text("Se le stanghette non cadono dove senti l'«uno», spostale:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(shape = Sq, onClick = { shift -= 1 }) { Text("◀ 1/16") }
                        OutlinedButton(shape = Sq, onClick = { shift += 1 }) { Text("1/16 ▶") }
                        OutlinedButton(shape = Sq, onClick = { shift -= 4 }) { Text("◀ 1/4") }
                    }
                    Text("Prime note: " + r.notes.take(10).joinToString(" ") { Pitch.name(it.midi, 0, italian) },
                        style = MaterialTheme.typography.bodySmall)
                    Button(shape = Sq, onClick = {
                        val events = Transcriber.quantize(r.notes, bpm, offset)
                        val song = Song(id = "", title = fileName.substringBeforeLast('.').ifBlank { "Trascrizione" }, tuning = tuning,
                            bpm = bpm.roundToInt(), beats = if (beats == 6) 6 else beats, beatUnit = if (beats == 6) 8 else 4,
                            events = events, source = (localUri ?: uri).toString(), sourceOffset = offset, sourceBpm = bpm)
                        onDone(Fretting.assign(song))
                    }, modifier = Modifier.fillMaxWidth()) { Text("Crea spartito e tab") }
                } }
            }
        }
    }
}

/** Le note riconosciute nel tempo: un'occhiata per capire se l'analisi ha senso. */
@Composable
private fun PitchStrip(r: Transcriber.Result, tuning: List<Int>) {
    val c = MaterialTheme.colorScheme.primary
    val g = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val end = r.notes.last().end.coerceAtLeast(1.0)
        val lo = tuning.first() - 1; val hi = maxOf(r.notes.maxOf { it.midi }, tuning.last() + 5) + 1
        val yOf = { m: Int -> size.height * (1f - (m - lo).toFloat() / (hi - lo)) }
        tuning.forEach { drawLine(g.copy(alpha = 0.3f), Offset(0f, yOf(it)), Offset(size.width, yOf(it)), 1f) }
        r.notes.forEach { n ->
            val x0 = (n.start / end * size.width).toFloat(); val x1 = (n.end / end * size.width).toFloat()
            drawLine(c, Offset(x0, yOf(n.midi)), Offset(maxOf(x1, x0 + 2f), yOf(n.midi)), 4f)
        }
    }
}
