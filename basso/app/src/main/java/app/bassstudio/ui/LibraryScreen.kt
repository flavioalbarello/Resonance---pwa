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
    onCreate: (SongProps, String) -> Unit,
    onImported: (Song) -> Unit,
    onTranscribe: () -> Unit,
    onDelete: (Song) -> Unit,
    onDuplicate: (Song) -> Unit,
    folders: Set<String> = emptySet(),
    onMove: (Song, String) -> Unit = { _, _ -> },
    onFolders: (Set<String>) -> Unit = {},
    folder: String = "",
    onFolder: (String) -> Unit = {},
    onExport: () -> Unit = {},
    onSync: () -> Unit = {},
    onImport: () -> Unit = {},
    lastBackup: Long = 0,
) {
    var mainMenu by remember { mutableStateOf(false) }
    var newDialog by remember { mutableStateOf(false) }
    var folderDialog by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<Song?>(null) }
    var deleteFolder by remember { mutableStateOf<String?>(null) }
    val allFolders = (folders + songs.map { it.folder }.filter { it.isNotEmpty() }).sorted()
    val shown = songs.filter { it.folder == folder }
    androidx.activity.compose.BackHandler(enabled = folder.isNotEmpty()) { onFolder("") }
    var pasteDialog by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Song?>(null) }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (folder.isEmpty()) "Bass Studio" else "▸ $folder") },
            navigationIcon = { if (folder.isNotEmpty()) TextButton(onClick = { onFolder("") }) { Text("←", fontSize = 22.sp) } },
            actions = {
            if (folder.isNotEmpty()) TextButton(onClick = { deleteFolder = folder }) { Text("Elimina cartella") }
            Box {
                TextButton(onClick = { mainMenu = true }) { Text("⋮", fontSize = 20.sp) }
                DropdownMenu(expanded = mainMenu, onDismissRequest = { mainMenu = false }) {
                    DropdownMenuItem(text = { Text("Nomi delle note: " + if (italian) "Do Re Mi → passa a C D E" else "C D E → passa a Do Re Mi") },
                        onClick = { mainMenu = false; onItalian(!italian) })
                    DropdownMenuItem(text = { Text("Sincronizza via Wi-Fi con un altro dispositivo") }, onClick = { mainMenu = false; onSync() })
                    DropdownMenuItem(text = { Text("Salva archivio (brani, audio, progressi)…") }, onClick = { mainMenu = false; onExport() })
                    DropdownMenuItem(text = { Text("Ripristina da archivio…") }, onClick = { mainMenu = false; onImport() })
                    DropdownMenuItem(enabled = false, onClick = {}, text = {
                        Text(if (lastBackup > 0) "Copia automatica: Documenti/BassStudio\n" +
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastBackup))
                            else "Copia automatica in Documenti/BassStudio: non ancora fatta", style = MaterialTheme.typography.bodySmall)
                    })
                }
            }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(shape = Sq, onClick = { newDialog = true }, modifier = Modifier.weight(1f)) { Text("+ Nuovo") }
                FilledTonalButton(shape = Sq, onClick = onTranscribe, modifier = Modifier.weight(1f)) { Text("Da audio") }
                FilledTonalButton(shape = Sq, onClick = { pasteDialog = true }, modifier = Modifier.weight(1f)) { Text("Incolla tab") }
            }
            Spacer(Modifier.height(8.dp))
            if (folder.isEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                allFolders.forEach { f ->
                    androidx.compose.material3.AssistChip(onClick = { onFolder(f) },
                        label = { Text("▸ $f (${songs.count { it.folder == f }})") })
                }
                androidx.compose.material3.AssistChip(onClick = { folderDialog = true }, label = { Text("+ Cartella") })
            }
            Spacer(Modifier.height(8.dp))
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (folder.isNotEmpty()) "Cartella vuota.\nI brani nuovi creati qui finiscono in «$folder»;\ngli altri si spostano dal menu ⋮ del brano."
                        else "Nessun brano.\nCrea una linea, incolla una tab di testo\no trascrivi un audio di basso isolato.",
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { s ->
                    var menu by remember { mutableStateOf(false) }
                    Panel(Modifier.fillMaxWidth().clickable { onOpen(s) }) {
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
                                    DropdownMenuItem(text = { Text("Sposta in cartella") }, onClick = { menu = false; moving = s })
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
        onDismiss = { newDialog = false }) { newDialog = false; onCreate(it, folder) }
    if (pasteDialog) PasteTabDialog(onDismiss = { pasteDialog = false }) { pasteDialog = false; onImported(it.copy(folder = folder)) }
    if (folderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { folderDialog = false }, title = { Text("Nuova cartella") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nome del progetto") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { folderDialog = false; if (name.isNotBlank()) { onFolders(folders + name.trim()); onFolder(name.trim()) } }) { Text("Crea") } },
            dismissButton = { TextButton(onClick = { folderDialog = false }) { Text("Annulla") } })
    }
    moving?.let { s ->
        AlertDialog(onDismissRequest = { moving = null }, title = { Text("Sposta «${s.title}»") },
            text = {
                Column {
                    (listOf("") + allFolders).forEach { f ->
                        TextButton(onClick = { moving = null; onMove(s, f) }) { Text((if (s.folder == f) "✓ " else "") + if (f.isEmpty()) "Fuori dalle cartelle" else "▸ $f") }
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton(onClick = { moving = null }) { Text("Annulla") } })
    }
    deleteFolder?.let { f ->
        AlertDialog(onDismissRequest = { deleteFolder = null }, title = { Text("Eliminare la cartella «$f»?") },
            text = { Text("I brani non vengono cancellati: tornano fuori dalle cartelle.") },
            confirmButton = { TextButton(onClick = {
                deleteFolder = null
                songs.filter { it.folder == f }.forEach { onMove(it, "") }
                onFolders(folders - f); onFolder("")
            }) { Text("Elimina cartella") } },
            dismissButton = { TextButton(onClick = { deleteFolder = null }) { Text("Annulla") } })
    }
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
