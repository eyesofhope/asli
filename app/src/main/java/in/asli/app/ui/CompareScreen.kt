package `in`.asli.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.asli.app.AsliViewModel
import `in`.asli.app.Scored
import `in`.asli.core.Nutrient
import `in`.asli.core.Risk

@Composable
fun CompareScreen(model: AsliViewModel, first: String, second: String, onBack: () -> Unit) {
    val history by model.history.collectAsStateWithLifecycle()
    val pair = listOfNotNull(history.firstOrNull { it.product.barcode == first }, history.firstOrNull { it.product.barcode == second })

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar("Side by side", onBack)
        if (pair.size < 2) return@Column
        val (a, b) = pair
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { item ->
                    Column(Modifier.weight(1f)) {
                        ScoreChip(item.assessment)
                        Gap(8.dp)
                        Text(item.product.name, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(item.assessment.verdict.title, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            val basis = when {
                a.assessment.isDrink && b.assessment.isDrink -> "Per 100 ml"
                !a.assessment.isDrink && !b.assessment.isDrink -> "Per 100 g"
                else -> "Per 100 g / ml"
            }
            SectionTitle(basis, "lower is better")
            fun value(item: Scored, n: Nutrient) = item.assessment.readings.firstOrNull { it.nutrient == n }?.value
            Nutrient.entries.forEach { n -> CompareRow("${n.label} (${n.unit})", value(a, n), value(b, n), lowerWins = true) }
            CompareRow("Additives of concern", concerns(a), concerns(b), lowerWins = true)
            CompareRow("Protein (g)", a.product.nutrients.proteinG, b.product.nutrients.proteinG, lowerWins = false)
            CompareRow("Fibre (g)", a.product.nutrients.fibreG, b.product.nutrients.fibreG, lowerWins = false)
            Gap(32.dp)
        }
    }
}

private fun concerns(item: Scored): Double? =
    if (item.product.ingredientsText.isBlank()) null
    else item.assessment.additives.count { it.risk == Risk.HIGH || it.risk == Risk.MODERATE || it.risk == Risk.LIMITED }.toDouble()

@Composable
private fun CompareRow(label: String, a: Double?, b: Double?, lowerWins: Boolean) {
    val winner = if (a == null || b == null || a == b) null else if ((a < b) == lowerWins) 0 else 1
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(a, b).forEachIndexed { i, v ->
                Column(Modifier.weight(1f)) {
                    Text(v?.let(::number) ?: "Not stated", style = if (v == null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Start)
                    if (winner == i) Text("Better", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    Hairline()
}
