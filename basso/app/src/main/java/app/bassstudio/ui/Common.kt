package app.bassstudio.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.bassstudio.R
import app.bassstudio.core.Pitch
import app.bassstudio.core.Speller
import app.bassstudio.core.Tunings
import java.io.File

val Bravura = FontFamily(Font(R.font.bravura))

@Composable
fun BassTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFFE9B949), onPrimary = Color(0xFF231A00), secondary = Color(0xFF9CC3FF),
        tertiary = Color(0xFFFF9E5A), surface = Color(0xFF15181F), background = Color(0xFF15181F),
        onSurface = Color(0xFFE8E6E1), onSurfaceVariant = Color(0xFF9A9A9A), surfaceVariant = Color(0xFF252A34),
    ) else lightColorScheme(
        primary = Color(0xFF8A5A00), secondary = Color(0xFF2E5AAC), tertiary = Color(0xFFE06A00),
        surface = Color(0xFFFFFDF8), background = Color(0xFFFFFDF8), onSurface = Color(0xFF16130E),
        onSurfaceVariant = Color(0xFF7A7468), surfaceVariant = Color(0xFFF1ECE2),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

object Prefs {
    fun italian(ctx: Context) = ctx.getSharedPreferences("p", 0).getBoolean("italian", true)
    fun setItalian(ctx: Context, v: Boolean) = ctx.getSharedPreferences("p", 0).edit().putBoolean("italian", v).apply()
    fun voice(ctx: Context) = runCatching { app.bassstudio.core.Voice.valueOf(ctx.getSharedPreferences("p", 0).getString("voice", "FINGER")!!) }
        .getOrDefault(app.bassstudio.core.Voice.FINGER)
    fun setVoice(ctx: Context, v: app.bassstudio.core.Voice) = ctx.getSharedPreferences("p", 0).edit().putString("voice", v.name).apply()
    fun folders(ctx: Context): Set<String> = ctx.getSharedPreferences("p", 0).getStringSet("folders", emptySet())!!.toSet()
    fun setFolders(ctx: Context, v: Set<String>) = ctx.getSharedPreferences("p", 0).edit().putStringSet("folders", v).apply()
}

/** Scelta di corde e accordatura: i preset, più ogni corda alzabile o abbassabile di un semitono. */
@Composable
fun TuningPicker(strings: List<Int>, italian: Boolean, onChange: (List<Int>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Corde", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (n in 4..7) FilterChip(selected = strings.size == n, onClick = { onChange(Tunings.standard(n).strings) }, label = { Text("$n") })
        }
        Text("Accordatura", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tunings.presets[strings.size].orEmpty().forEach { p ->
                FilterChip(selected = p.strings == strings, onClick = { onChange(p.strings) }, label = { Text(p.name) })
            }
        }
        Text("Corda per corda (dalla più grave)", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            strings.forEachIndexed { i, m ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TextButton(onClick = { onChange(strings.toMutableList().also { it[i] = m + 1 }) }) { Text("▲") }
                    Text(Pitch.name(m, 0, italian), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { onChange(strings.toMutableList().also { it[i] = m - 1 }) }) { Text("▼") }
                }
            }
        }
    }
}

data class SongProps(val title: String, val tuning: List<Int>, val bpm: Int, val beats: Int, val beatUnit: Int, val key: Int)

@Composable
fun SongPropsDialog(title: String, initial: SongProps, italian: Boolean, showTuning: Boolean, onDismiss: () -> Unit, onOk: (SongProps) -> Unit) {
    var name by remember { mutableStateOf(initial.title) }
    var tuning by remember { mutableStateOf(initial.tuning) }
    var bpm by remember { mutableStateOf(initial.bpm.toString()) }
    var time by remember { mutableStateOf(initial.beats to initial.beatUnit) }
    var key by remember { mutableIntStateOf(initial.key) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Titolo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(bpm, { bpm = it.filter(Char::isDigit).take(3) }, label = { Text("Tempo (BPM)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text("Tempo in chiave", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(4 to 4, 3 to 4, 2 to 4, 5 to 4, 6 to 8, 12 to 8, 7 to 8, 2 to 2).forEach { t ->
                        FilterChip(selected = time == t, onClick = { time = t }, label = { Text("${t.first}/${t.second}") })
                    }
                }
                Text("Tonalità: ${Speller.keyName(key, italian)}", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (key > -7) key-- }) { Text("− ♭") }
                    Text(if (key == 0) "nessuna alterazione" else "${kotlin.math.abs(key)} ${if (key > 0) "♯" else "♭"}")
                    TextButton(onClick = { if (key < 7) key++ }) { Text("+ ♯") }
                }
                if (showTuning) TuningPicker(tuning, italian) { tuning = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onOk(SongProps(name.ifBlank { "Senza titolo" }, tuning, bpm.toIntOrNull()?.coerceIn(20, 400) ?: 100, time.first, time.second, key))
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}

fun shareText(ctx: Context, subject: String, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, text)
    ctx.startActivity(Intent.createChooser(i, "Condividi tablatura"))
}

fun shareFile(ctx: Context, name: String, mime: String, content: String) {
    val dir = File(ctx.cacheDir, "export").apply { mkdirs() }
    val f = File(dir, name.replace(Regex("[^A-Za-z0-9._ -]"), "_"))
    f.writeText(content)
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Esporta"))
}

