package `in`.asli.app.ui

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.asli.app.AsliViewModel
import `in`.asli.app.ProductUi
import `in`.asli.app.R
import `in`.asli.app.ui.theme.colour
import `in`.asli.core.Additive
import `in`.asli.core.Ingredients
import `in`.asli.core.Level
import `in`.asli.core.NutrientReading
import `in`.asli.core.Product
import `in`.asli.core.Profile
import `in`.asli.core.Risk
import `in`.asli.core.Shop
import `in`.asli.core.Verdict

@Composable
fun ProductScreen(
    model: AsliViewModel,
    barcode: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onLabel: () -> Unit,
    onYou: () -> Unit,
) {
    val all by model.products.collectAsStateWithLifecycle()
    val state = all[barcode] ?: ProductUi.Loading
    val context = LocalContext.current
    LaunchedEffect(barcode) { model.load(barcode) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar("", onBack) {
            if (state is ProductUi.Ready) {
                IconAction(R.drawable.ic_share, "Share this result") {
                    val a = state.assessment
                    val text = buildString {
                        append("${state.product.name} ${state.product.brand}".trim())
                        append(": ${a.verdict.title}")
                        a.score?.let { append(" ($it/100)") }
                        if (a.highWarnings.isNotEmpty()) append("\nHigh in ${a.highWarnings.joinToString { it.label.lowercase() }}")
                        append("\nChecked with Asli. Read the pack too.")
                    }
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    context.startActivity(Intent.createChooser(send, null))
                }
            }
        }
        when (state) {
            ProductUi.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            ProductUi.NotFound -> Empty(
                "Not in the database yet",
                "Barcode $barcode isn't listed. Photograph the label and you'll get a result in a few seconds.",
                "Read the label", onLabel,
            )
            ProductUi.Offline -> Empty(
                "Can't reach the database",
                "This one isn't saved on your phone. Check your connection, or read the label directly, which works offline.",
                "Try again", { model.load(barcode) }, "Read the label" to onLabel,
            )
            is ProductUi.Ready -> ProductBody(model, state, onOpen, onLabel, onYou)
        }
    }
}

@Composable
private fun Empty(title: String, message: String, action: String, onAction: () -> Unit, second: Pair<String, () -> Unit>? = null) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Gap(12.dp)
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Gap(24.dp)
        Button(onClick = onAction, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(action) }
        second?.let { (label, run) -> TextButton(onClick = run) { Text(label) } }
    }
}

@Composable
private fun ProductBody(model: AsliViewModel, state: ProductUi.Ready, onOpen: (String) -> Unit, onLabel: () -> Unit, onYou: () -> Unit) {
    val (product, a, fromUser, alternatives) = state
    val concerns by model.concerns.collectAsStateWithLifecycle()
    val alerts = remember(product, a, concerns) { Profile.alerts(product, a, concerns) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(product.name, style = MaterialTheme.typography.headlineLarge)
                val meta = listOf(displayBrand(product.brand), displayQuantity(product.quantity)).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PackPhoto(
                imageUrl = product.imageUrl,
                name = product.name,
                modifier = Modifier.padding(start = 12.dp).size(88.dp),
                padding = 4.dp,
                fallbackSize = 44.dp,
            )
        }
        SectionTitle("Health overview")
        VerdictBlock(state)

        if (a.highWarnings.isNotEmpty()) {
            Gap(16.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                a.highWarnings.forEach {
                    WarningHexagon(when (it.name) { "SAT_FAT" -> "sat fat"; "SODIUM" -> "salt"; else -> "sugar" })
                }
            }
        }

        a.dataWarnings.forEach { Gap(8.dp); Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

        if (a.verdict == Verdict.UNKNOWN) {
            Gap(12.dp)
            if (a.missing.isNotEmpty()) Text("Missing: ${a.missing.joinToString()}.", style = MaterialTheme.typography.titleSmall)
            Gap(8.dp)
            Button(onClick = onLabel, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Read the label to finish") }
        }

        SectionTitle("For you")
        if (concerns.isEmpty()) {
            Text("Tell us about allergies or conditions and we'll flag them here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextLink("Set up your profile", Modifier.padding(top = 4.dp), onClick = onYou)
        } else if (alerts.isEmpty()) {
            Text("Nothing on your list turned up. Still check the pack for allergens.")
        } else {
            alerts.forEach { alert ->
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 6.dp, end = 10.dp)) { Dot(Verdict.LIMIT.colour) }
                    Column {
                        Text(alert.concern.label, style = MaterialTheme.typography.titleSmall)
                        Text(alert.message)
                    }
                }
            }
        }

        if (a.claimChecks.isNotEmpty()) {
            SectionTitle("Name vs. label")
            a.claimChecks.forEach {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(it.claim, style = MaterialTheme.typography.titleSmall)
                    Text(it.finding)
                }
                Hairline()
            }
        }

        if (a.readings.isNotEmpty()) {
            SectionTitle("What's in it", if (a.isDrink) "per 100 ml" else "per 100 g")
            a.readings.forEach { NutrientRow(it) }
            a.sugarTeaspoonsPer100?.takeIf { it >= 0.5 }?.let {
                Gap(4.dp)
                val teaspoons = Math.round(it * 2) / 2.0
                val spoon = if (teaspoons == 1.0) "teaspoon" else "teaspoons"
                Text("That sugar is about ${number(teaspoons)} $spoon in every 100 ${if (a.isDrink) "ml" else "g"}.", style = MaterialTheme.typography.titleSmall)
            }
            val n = product.nutrients
            val extras = listOfNotNull(
                n.energyKcal?.let { "Energy" to "${number(it)} kcal" },
                n.proteinG?.let { "Protein" to "${number(it)} g" },
                n.fibreG?.let { "Fibre" to "${number(it)} g" },
                n.totalFatG?.let { "Total fat" to "${number(it)} g" },
                n.carbsG?.let { "Carbohydrate" to "${number(it)} g" },
                n.transFatG?.let { "Trans fat" to "${number(it)} g" },
            )
            extras.forEach { (label, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label); Text(value, style = MaterialTheme.typography.titleSmall)
                }
                Hairline()
            }
        }

        SectionTitle("Product overview")
        OverviewRow("Brand", displayBrand(product.brand).ifBlank { "Not listed" })
        OverviewRow("Pack size", displayQuantity(product.quantity).ifBlank { "Not listed" })
        OverviewRow("Shelf", shelfLine(product))
        OverviewRow("Processing", novaLine(product.novaGroup))
        if (product.categories.isNotEmpty()) {
            OverviewRow("Listed as", product.categories.takeLast(3).joinToString(", ") { it.substringAfter(':').replace('-', ' ') })
        }

        SectionTitle("Additives", if (a.additives.isEmpty()) null else "tap for why")
        if (a.additives.isEmpty()) {
            Text(if (product.ingredientsText.isBlank()) "No ingredient list, so we can't check." else "None found in the listed ingredients.")
        } else a.additives.forEach { AdditiveRow(it) }

        SectionTitle("Ingredients")
        if (product.ingredientsText.isBlank()) {
            Text("Not listed in the database.")
            TextLink("Add from the pack", Modifier.padding(top = 4.dp), onClick = onLabel)
        } else {
            var expanded by rememberSaveable(product.barcode) { mutableStateOf(false) }
            var overflowing by remember(product.ingredientsText) { mutableStateOf(false) }
            SelectionContainer {
                Text(
                    product.ingredientsText, maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflowing = it.hasVisualOverflow },
                    modifier = Modifier.clickable(enabled = overflowing || expanded) { expanded = !expanded },
                )
            }
            if (overflowing) TextLink(if (expanded) "Show less" else "Show all", Modifier.padding(top = 4.dp)) { expanded = !expanded }
            if (a.hiddenSugars.isNotEmpty()) Text("Sugar appears as: ${a.hiddenSugars.joinToString()}.", style = MaterialTheme.typography.titleSmall)
            val allergens = Ingredients.allergens(product)
            if (allergens.isNotEmpty()) { Gap(4.dp); Text("Allergens: ${allergens.joinToString()}.", style = MaterialTheme.typography.titleSmall) }
        }

        if (a.breakdown.isNotEmpty()) {
            SectionTitle("How we got ${a.score}", "starts at 100")
            a.breakdown.forEach { line ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(line.label, style = MaterialTheme.typography.titleSmall)
                        Text(line.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (line.points > 0) "+${line.points}" else "${line.points}", style = MaterialTheme.typography.titleLarge)
                }
                Hairline()
            }
            a.capReason?.let { Gap(8.dp); Text("$it.", style = MaterialTheme.typography.titleSmall) }
        }

        if (alternatives.isNotEmpty()) {
            SectionTitle("Better picks", "same shelf")
            alternatives.forEach { alt ->
                Row(Modifier.fillMaxWidth().clickable { onOpen(alt.product.barcode) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    ScoreChip(alt.assessment)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(alt.product.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(alt.product.brand, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(painterResource(R.drawable.ic_chevron), contentDescription = null)
                }
                Hairline()
            }
        }

        SectionTitle("About this result")
        Text(
            if (fromUser) "From the label you scanned." else "Data: ${product.source}. Recipes change, so trust the pack over us.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("A guide for everyday choices, not medical advice. Barcode ${product.barcode}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Gap(12.dp)
        OutlinedButton(onClick = onLabel, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(if (fromUser) "Edit my label" else "Something wrong? Read the label")
        }
        if (fromUser) TextLink("Remove my version", Modifier.padding(top = 8.dp)) { model.discardLabel(product.barcode) }
        Gap(32.dp)
    }
}

private fun shelfLine(p: Product): String =
    Shop.shelf(p)?.label
        ?: p.categories.lastOrNull()?.substringAfter(':')?.replace('-', ' ')
            ?.replaceFirstChar { it.titlecase() }?.takeIf { it.isNotBlank() }
        ?: "Not listed"

private fun novaLine(nova: Int?): String = when (nova) {
    1 -> "NOVA 1 · Unprocessed or minimally processed"
    2 -> "NOVA 2 · Processed culinary ingredient"
    3 -> "NOVA 3 · Processed"
    4 -> "NOVA 4 · Ultra-processed"
    else -> "Not listed"
}

@Composable
private fun OverviewRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
    }
    Hairline()
}

@Composable
private fun VerdictBlock(state: ProductUi.Ready) {
    val a = state.assessment
    val shown = remember(state.product.barcode) { Animatable(0f) }
    LaunchedEffect(a.score) { shown.animateTo((a.score ?: 0).toFloat(), tween(550)) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(a.verdict.colour).padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(a.verdict.title, style = MaterialTheme.typography.displaySmall, color = Color.White, modifier = Modifier.weight(1f))
            a.score?.let { score ->
                Row(Modifier.clearAndSetSemantics { contentDescription = "Score $score out of 100" }, verticalAlignment = Alignment.Bottom) {
                    Text(shown.value.toInt().toString(), style = MaterialTheme.typography.displayLarge, color = Color.White)
                    Text("/100", color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 10.dp))
                }
            }
        }
        Gap(4.dp)
        Text(a.verdict.summary, color = Color.White)
    }
}

@Composable
private fun NutrientRow(r: NutrientReading) {
    val colour = when (r.level) { Level.HIGH -> Verdict.AVOID.colour; Level.MODERATE -> Verdict.OKAY.colour; Level.LOW -> Verdict.GOOD.colour }
    val word = when (r.level) { Level.HIGH -> "High"; Level.MODERATE -> "Medium"; Level.LOW -> "Low" }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val tick = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(r.nutrient.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text("${number(r.value)} ${r.nutrient.unit}", style = MaterialTheme.typography.titleLarge)
            Text(word, style = MaterialTheme.typography.labelLarge, color = Color.White, textAlign = TextAlign.Center,
                modifier = Modifier.padding(start = 10.dp).clip(RoundedCornerShape(6.dp)).background(colour).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Gap(6.dp)
        // The notch marks where "High" begins; the bar ends at twice that.
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val radius = CornerRadius(size.height / 2)
            drawRoundRect(track, cornerRadius = radius)
            val filled = (r.value / (r.highAbove * 2)).toFloat().coerceIn(0f, 1f)
            if (filled > 0f) drawRoundRect(colour, size = Size(size.width * filled, size.height), cornerRadius = radius)
            drawRect(tick, topLeft = Offset(size.width / 2 - 1.dp.toPx(), -2.dp.toPx()), size = Size(2.dp.toPx(), size.height + 4.dp.toPx()))
        }
        Gap(4.dp)
        Text("High above ${number(r.highAbove)} ${r.nutrient.unit}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AdditiveRow(additive: Additive) {
    var open by rememberSaveable(additive.code) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(additive.code, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(additive.name, style = MaterialTheme.typography.titleSmall)
                Text(additive.role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Dot(additive.risk.colour)
            Text(if (additive.risk == Risk.UNKNOWN) "Unreviewed" else if (additive.risk == Risk.LOW) "OK" else additive.risk.label,
                style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
        }
        if (open) {
            Gap(6.dp)
            Text(additive.note)
            if (additive.source.isNotEmpty()) Text("Source: ${additive.source}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Hairline()
}
