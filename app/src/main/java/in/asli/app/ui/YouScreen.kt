package `in`.asli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.asli.app.AsliViewModel
import `in`.asli.core.Concern

@Composable
fun YouScreen(model: AsliViewModel, onBack: () -> Unit) {
    val selected by model.concerns.collectAsStateWithLifecycle()
    val history by model.history.collectAsStateWithLifecycle()
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar("You", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("What should we watch for?", style = MaterialTheme.typography.headlineLarge)
            Gap(6.dp)
            Text("Stays on this phone. No account. It adds warnings for you but never changes a product's score.")
            Concern.entries.groupBy { it.group }.forEach { (group, items) ->
                Gap(18.dp)
                Text(group, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items.forEach { c -> FilterChip(selected = c in selected, onClick = { model.toggle(c) }, label = { Text(c.label) }) }
                }
            }

            SectionTitle("How scoring works")
            Text(
                "Every product starts at 100. Points come off for sugar, saturated fat, sodium, energy density, trans fat, " +
                    "additives of concern and ultra-processing. Fibre and protein add a little back.\n\n" +
                    "Being high in sugar, fat or salt caps the score at 49; high in two or more caps it at 34.\n\n" +
                    "If key numbers or the ingredient list are missing we don't guess, and we never call such a product good.\n\n" +
                    "No brand can pay to change a score."
            )
            SectionTitle("Where the limits come from")
            Text(
                "FSSAI has not notified its warning-label limits yet. In November 2026 the Supreme Court asked it to base them on " +
                    "total sugar, saturated fat and salt. Until then we use, per 100 g of solid food: 21 g sugar, 5 g saturated fat, " +
                    "450 mg sodium (from FSSAI's 2022 draft). For drinks, per 100 ml: 5 g, 3 g and 100 mg (Chile's warning-label law)."
            )
            SectionTitle("Data")
            Text(
                "Product data © Open Food Facts contributors, under the Open Database License. Volunteers enter it, so it can be " +
                    "wrong or out of date. Asli is a guide, not medical advice."
            )
            if (history.isNotEmpty()) {
                Gap(12.dp)
                TextLink("Clear scan history") { confirmClear = true }
            }
            Gap(32.dp)
        }
    }
    if (confirmClear) {
        ClearHistoryDialog(
            onDismiss = { confirmClear = false },
            onConfirm = { confirmClear = false; model.clearHistory() },
        )
    }
}
