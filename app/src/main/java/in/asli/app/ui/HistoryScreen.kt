package `in`.asli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.asli.app.AsliViewModel

@Composable
fun HistoryScreen(model: AsliViewModel, onBack: () -> Unit, onOpen: (String) -> Unit, onCompare: (String, String) -> Unit) {
    val history by model.history.collectAsStateWithLifecycle()
    var comparing by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(listOf<String>()) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar(if (comparing) "Pick two" else "Your scans", onBack) {
            if (history.size >= 2) TextButton(onClick = { comparing = !comparing; picked = emptyList() }) { Text(if (comparing) "Cancel" else "Compare") }
        }
        if (history.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                Text("Products you check will be listed here, on this phone only.", textAlign = TextAlign.Center)
            }
        }
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding()) {
            items(history, key = { it.product.barcode }) { (product, assessment) ->
                val code = product.barcode
                fun choose() {
                    if (!comparing) return onOpen(code)
                    picked = if (code in picked) picked - code else picked + code
                    if (picked.size == 2) {
                        val (a, b) = picked
                        comparing = false
                        picked = emptyList()
                        onCompare(a, b)
                    }
                }
                Row(Modifier.fillMaxWidth().clickable { choose() }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ScoreChip(assessment)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(product.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(assessment.verdict.title, product.brand).filter { it.isNotBlank() }.joinToString("  ·  "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    if (comparing) Checkbox(code in picked, { choose() })
                }
                Hairline()
            }
            if (!comparing) {
                item {
                    TextButton(onClick = { confirmClear = true }, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text("Clear this list")
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear your scans?") },
            text = { Text("Removes every scan from this list on this phone. Labels you've saved stay saved.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; model.clearHistory() }) { Text("Clear list") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep") } },
        )
    }
}
