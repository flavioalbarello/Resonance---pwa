package app.bassstudio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.bassstudio.core.AsciiTab
import app.bassstudio.core.Song
import app.bassstudio.core.Tunings
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    songs: List<Song>,
    italian: Boolean,
    onItalian: (Boolean) -> Unit,
    onOpen: (Song) -> Unit,
    onCreate: (SongProps) -> Unit,
    onImported: (Song) -> Unit,
    onTranscribe: () -> Unit,
    onDelete: (Song) -> Unit,
    onDuplicate: (Song) -> Unit,
) {
    var newDialog by remember { mutableStateOf(false) }
    var pasteDialog by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Song?>(null) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Bass Studio") }, actions = {
            Text(if (italian) "Do Re Mi" else "C D E", style = MaterialTheme.typography.labelMedium)
            Switch(checked = italian, onCheckedChange = onItalian, modifier = Modifier.padding(horizontal = 8.dp))
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { newDialog = true }, modifier = Modifier.weight(1f)) { Text("+ Nuovo") }
                FilledTonalButton(onClick = onTranscribe, modifier = Modifier.weight(1f)) { Text("Da audio") }
                FilledTonalButton(onClick = { pasteDialog = true }, modifier = Modifier.weight(1f)) { Text("Incolla tab") }
            }
            Spacer(Modifier.height(12.dp))
            if (songs.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nessun brano.\nCrea una linea, incolla una tab di testo\no trascrivi un audio di basso isolato.",
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(songs, key = { it.id }) { s ->
                    var menu by remember { mutableStateOf(false) }
                    Card(Modifier.fillMaxWidth().clickable { onOpen(s) }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.title, style = MaterialTheme.typography.titleMedium)
                                val measures = (s.totalTicks + s.measureTicks - 1) / s.measureTicks
                                Text("${s.tuning.size} corde · ${Tunings.describe(s.tuning, italian)} · ${s.bpm} BPM · $measures batt.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.modified)) +
                                    if (s.source.isNotEmpty()) " · da audio" else "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box {
                                TextButton(onClick = { menu = true }) { Text("⋮", fontSize = 20.sp) }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Duplica") }, onClick = { menu = false; onDuplicate(s) })
                                    DropdownMenuItem(text = { Text("Elimina") }, onClick = { menu = false; toDelete = s })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (newDialog) SongPropsDialog("Nuovo brano", SongProps("Nuova linea", Tunings.standard(4).strings, 100, 4, 4, 0), italian, true,
        onDismiss = { newDialog = false }) { newDialog = false; onCreate(it) }
    if (pasteDialog) PasteTabDialog(onDismiss = { pasteDialog = false }) { pasteDialog = false; onImported(it) }
    toDelete?.let { s ->
        AlertDialog(onDismissRequest = { toDelete = null }, title = { Text("Eliminare «${s.title}»?") },
            text = { Text("Il brano viene cancellato da questo telefono.") },
            confirmButton = { TextButton(onClick = { onDelete(s); toDelete = null }) { Text("Elimina") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annulla") } })
    }
}

@Composable
fun PasteTabDialog(onDismiss: () -> Unit, onOk: (Song) -> Unit) {
    var text by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("Tab importata") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Incolla una tab di testo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Righe come G|--3--5--| per ogni corda. Il ritmo si ricava dalla distanza fra i numeri dentro ogni battuta.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(title, { title = it }, label = { Text("Titolo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(text, { text = it }, label = { Text("Tablatura") }, modifier = Modifier.fillMaxWidth().height(220.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                runCatching { AsciiTab.parse(text, title) }
                    .onSuccess { onOk(it.song) }
                    .onFailure { error = it.message }
            }) { Text("Importa") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } },
    )
}
