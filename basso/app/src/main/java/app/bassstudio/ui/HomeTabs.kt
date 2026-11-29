package app.bassstudio.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp

/** Due schede in basso: i brani e gli esercizi. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeTabs(exercises: Boolean, onSelect: (Boolean) -> Unit, exercisesContent: @Composable () -> Unit, libraryContent: @Composable () -> Unit) {
    Scaffold(bottomBar = {
        NavigationBar {
            NavigationBarItem(selected = !exercises, onClick = { onSelect(false) }, icon = { Text("♫", fontSize = 20.sp) }, label = { Text("Brani") })
            NavigationBarItem(selected = exercises, onClick = { onSelect(true) }, icon = { Text("◎", fontSize = 20.sp) }, label = { Text("Esercizi") })
        }
    }) { pad ->
        Box(Modifier.padding(bottom = pad.calculateBottomPadding()).consumeWindowInsets(pad).fillMaxSize()) {
            if (exercises) Scaffold(topBar = { TopAppBar(title = { Text("Esercizi") }) }) { p ->
                Column(Modifier.padding(p)) { exercisesContent() }
            } else libraryContent()
        }
    }
}
