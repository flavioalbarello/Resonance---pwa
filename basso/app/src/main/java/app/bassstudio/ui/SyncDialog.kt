package app.bassstudio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.bassstudio.data.WifiSync

/** Finestra di sincronizzazione: finché è aperta, il dispositivo cerca l'altro e si lascia trovare. */
@Composable
fun SyncDialog(onStart: ((String) -> Unit) -> WifiSync, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val lines = remember { mutableStateListOf<String>() }
    var manual by remember { mutableStateOf("") }
    val main = remember { android.os.Handler(ctx.mainLooper) }
    val sync = remember { onStart { msg -> main.post { lines += msg } } }
    DisposableEffect(Unit) { sync.start(); onDispose { sync.stop() } }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Sincronizza via Wi-Fi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Apri questa finestra anche sull'altro dispositivo, sulla stessa rete Wi-Fi. Si trovano da soli; " +
                    "brani, audio, cartelle e progressi si allineano in tutte e due le direzioni (vince la modifica più recente).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
                Text("Se non si trovano (alcuni router lo bloccano), scrivi qui l'indirizzo che compare sull'altro:",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(manual, { manual = it }, singleLine = true, placeholder = { Text("192.168.1.20") }, modifier = Modifier.weight(1f))
                    OutlinedButton(shape = Sq, onClick = { if (manual.isNotBlank()) sync.connect(manual) }) { Text("Collega") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Chiudi") } },
    )
}
