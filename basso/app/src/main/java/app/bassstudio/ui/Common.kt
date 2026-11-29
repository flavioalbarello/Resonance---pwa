package app.bassstudio.ui

import kotlinx.serialization.builtins.serializer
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.bassstudio.R
import app.bassstudio.core.Pitch
import app.bassstudio.core.Speller
import app.bassstudio.core.Tunings
import java.io.File

val Bravura = FontFamily(Font(R.font.bravura))

val Garamond = FontFamily(Font(R.font.garamond, FontWeight.Normal), Font(R.font.garamond, FontWeight.Medium), Font(R.font.garamond, FontWeight.SemiBold))

/** Angoli vivi: righe e riquadri da tipografia musicale, non pillole. */
val Sq = RoundedCornerShape(3.dp)

/**
 * Due materiali, non due «temi»: di giorno la carta da musica (avorio, inchiostro, rosso sangue di
 * bue delle indicazioni di prova); di sera l'ebano della tastiera, l'osso dei segnatasti, l'ottone.
 */
@Composable
fun BassTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFFD9A441), onPrimary = Color(0xFF1A1208),
        primaryContainer = Color(0xFF2B2418), onPrimaryContainer = Color(0xFFEDE4D3),
        secondary = Color(0xFFB9AE98), onSecondary = Color(0xFF15120F),
        secondaryContainer = Color(0xFFEDE4D3), onSecondaryContainer = Color(0xFF15120F),
        tertiary = Color(0xFFD0573F), onTertiary = Color(0xFF15120F),
        tertiaryContainer = Color(0xFF3A1F18), onTertiaryContainer = Color(0xFFF3D5CC),
        background = Color(0xFF15120F), onBackground = Color(0xFFEDE4D3),
        surface = Color(0xFF15120F), onSurface = Color(0xFFEDE4D3),
        surfaceVariant = Color(0xFF221E18), onSurfaceVariant = Color(0xFFA39882),
        surfaceContainerLowest = Color(0xFF110E0B), surfaceContainerLow = Color(0xFF1A1612),
        surfaceContainer = Color(0xFF1D1914), surfaceContainerHigh = Color(0xFF221E18), surfaceContainerHighest = Color(0xFF29241D),
        surfaceTint = Color(0xFF15120F),
        outline = Color(0xFF6E6455), outlineVariant = Color(0xFF3A342B),
        error = Color(0xFFE26A5A), onError = Color(0xFF15120F),
        inverseSurface = Color(0xFFEDE4D3), inverseOnSurface = Color(0xFF15120F), inversePrimary = Color(0xFF9E2B25),
    ) else lightColorScheme(
        primary = Color(0xFF9E2B25), onPrimary = Color(0xFFF8F2E6),
        primaryContainer = Color(0xFFE8DCC2), onPrimaryContainer = Color(0xFF1C1813),
        secondary = Color(0xFF5E5446), onSecondary = Color(0xFFF8F2E6),
        secondaryContainer = Color(0xFF1C1813), onSecondaryContainer = Color(0xFFF4EEE1),
        tertiary = Color(0xFFB07A1F), onTertiary = Color(0xFFF8F2E6),
        tertiaryContainer = Color(0xFFF1E0BC), onTertiaryContainer = Color(0xFF3A2806),
        background = Color(0xFFF4EEE1), onBackground = Color(0xFF1C1813),
        surface = Color(0xFFF4EEE1), onSurface = Color(0xFF1C1813),
        surfaceVariant = Color(0xFFEAE2D1), onSurfaceVariant = Color(0xFF6B6152),
        surfaceContainerLowest = Color(0xFFFAF6EC), surfaceContainerLow = Color(0xFFF0E9DA),
        surfaceContainer = Color(0xFFEDE5D4), surfaceContainerHigh = Color(0xFFE8DFCC), surfaceContainerHighest = Color(0xFFE2D8C3),
        surfaceTint = Color(0xFFF4EEE1),
        outline = Color(0xFF8C8170), outlineVariant = Color(0xFFCFC5B2),
        error = Color(0xFFB3261E), onError = Color(0xFFF8F2E6),
        inverseSurface = Color(0xFF1C1813), inverseOnSurface = Color(0xFFF4EEE1), inversePrimary = Color(0xFFD9A441),
    )
    val base = Typography()
    fun serif(t: TextStyle, w: FontWeight = FontWeight.Medium) = t.copy(fontFamily = Garamond, fontWeight = w, letterSpacing = 0.sp)
    val type = base.copy(
        displaySmall = serif(base.displaySmall), headlineLarge = serif(base.headlineLarge), headlineMedium = serif(base.headlineMedium),
        headlineSmall = serif(base.headlineSmall), titleLarge = serif(base.titleLarge, FontWeight.SemiBold).copy(fontSize = 26.sp),
        titleMedium = serif(base.titleMedium, FontWeight.SemiBold).copy(fontSize = 19.sp),
        labelSmall = base.labelSmall.copy(letterSpacing = 1.2.sp),
    )
    val shapes = Shapes(extraSmall = RoundedCornerShape(2.dp), small = Sq, medium = RoundedCornerShape(4.dp), large = RoundedCornerShape(4.dp), extraLarge = RoundedCornerShape(6.dp))
    MaterialTheme(colorScheme = scheme, typography = type, shapes = shapes, content = content)
}

/** Riquadro da libreria: filetto sottile al posto dell'ombra. */
@Composable
fun Panel(modifier: Modifier = Modifier, accent: Boolean = false, content: @Composable () -> Unit) {
    androidx.compose.material3.Surface(modifier, shape = Sq,
        color = if (accent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(if (accent) 1.dp else 0.5.dp,
            if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant)) { content() }
}

object Prefs {
    fun italian(ctx: Context) = ctx.getSharedPreferences("p", 0).getBoolean("italian", true)
    fun setItalian(ctx: Context, v: Boolean) = ctx.getSharedPreferences("p", 0).edit().putBoolean("italian", v).apply()
    fun voice(ctx: Context) = runCatching { app.bassstudio.core.Voice.valueOf(ctx.getSharedPreferences("p", 0).getString("voice", "FINGER")!!) }
        .getOrDefault(app.bassstudio.core.Voice.FINGER)
    fun setVoice(ctx: Context, v: app.bassstudio.core.Voice) = ctx.getSharedPreferences("p", 0).edit().putString("voice", v.name).apply()
    private val tombSer = kotlinx.serialization.builtins.MapSerializer(String.serializer(), Long.serializer())
    /** Lapidi: cosa è stato cancellato e quando, perché la sincronizzazione non lo faccia risorgere. */
    fun tombs(ctx: Context, key: String): Map<String, Long> = runCatching {
        kotlinx.serialization.json.Json.decodeFromString(tombSer, ctx.getSharedPreferences("p", 0).getString(key, "{}")!!) }.getOrDefault(emptyMap())
    fun setTombs(ctx: Context, key: String, m: Map<String, Long>) =
        ctx.getSharedPreferences("p", 0).edit().putString(key, kotlinx.serialization.json.Json.encodeToString(tombSer, m)).apply()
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

