package `in`.asli.app.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import `in`.asli.app.AsliViewModel
import `in`.asli.app.scan.LabelReader
import `in`.asli.core.Additives
import `in`.asli.core.Barcode
import `in`.asli.core.Nutrients
import `in`.asli.core.Product
import `in`.asli.core.Scoring
import java.io.File
import kotlinx.coroutines.launch

private enum class Field(val label: String, val max: Double) {
    ENERGY("Energy (kcal)", 910.0),
    SUGAR("Total sugar (g)", 100.0),
    SAT_FAT("Saturated fat (g)", 100.0),
    SODIUM("Sodium (mg)", 40000.0),
    TOTAL_FAT("Total fat (g)", 100.0),
    TRANS_FAT("Trans fat (g)", 100.0),
    CARBS("Carbohydrate (g)", 100.0),
    PROTEIN("Protein (g)", 100.0),
    FIBRE("Fibre (g)", 100.0),
}

private fun Nutrients.of(f: Field) = when (f) {
    Field.ENERGY -> energyKcal
    Field.SUGAR -> sugarG
    Field.SAT_FAT -> satFatG
    Field.SODIUM -> sodiumMg
    Field.TOTAL_FAT -> totalFatG
    Field.TRANS_FAT -> transFatG
    Field.CARBS -> carbsG
    Field.PROTEIN -> proteinG
    Field.FIBRE -> fibreG
}

private fun String.toValue() = trim().replace(',', '.').toDoubleOrNull()

@Composable
fun LabelScreen(model: AsliViewModel, barcode: String, onBack: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by rememberSaveable { mutableStateOf("") }
    var brand by rememberSaveable { mutableStateOf("") }
    var ingredients by rememberSaveable { mutableStateOf("") }
    var drink by rememberSaveable { mutableStateOf(false) }
    var values by rememberSaveable { mutableStateOf(List(Field.entries.size) { "" }) }
    var share by rememberSaveable { mutableStateOf(false) }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var base by remember { mutableStateOf<Product?>(null) }

    LaunchedEffect(barcode) {
        val existing = model.existing(barcode)
        base = existing
        if (existing != null && !loaded) {
            name = existing.name
            brand = existing.brand
            ingredients = existing.ingredientsText
            drink = Scoring.isDrink(existing)
            values = Field.entries.map { f -> existing.nutrients.of(f)?.let(::number).orEmpty() }
        }
        loaded = true
    }

    fun read(uri: Uri) = scope.launch {
        busy = true
        val parsed = LabelReader.read(context, uri)
        busy = false
        if (parsed == null) { status = "Couldn't open that photo. Try another."; return@launch }
        val found = mutableListOf<String>()
        values = Field.entries.mapIndexed { i, f ->
            val v = parsed.nutrients.of(f)?.takeIf { it <= f.max }
            if (v != null) { found += f.label.substringBefore(" ("); number(Math.round(v * 100) / 100.0) } else values[i]
        }
        if (parsed.ingredientsText.isNotBlank()) { ingredients = parsed.ingredientsText; found += "ingredients" }
        status = if (found.isEmpty()) "Couldn't pick anything out. Get closer, flatten the pack and avoid glare."
        else "Read ${found.joinToString().lowercase()}. Check each against the pack before saving."
    }

    var photoPath by rememberSaveable { mutableStateOf("") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) read(Uri.fromFile(File(photoPath)))
    }
    fun takePhoto() {
        val dir = File(context.cacheDir, "labels").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "label-${System.currentTimeMillis()}.jpg")
        photoPath = file.absolutePath
        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) takePhoto() else status = "Camera is off. You can still pick a photo." }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) read(uri) }

    val numbers = values.mapIndexed { i, text -> text.toValue()?.takeIf { it >= 0 && it <= Field.entries[i].max } }
    val invalid = values.indices.filter { values[it].isNotBlank() && numbers[it] == null }.toSet()
    fun num(f: Field) = numbers[f.ordinal]
    val crossError = when {
        num(Field.SUGAR) != null && num(Field.CARBS) != null && num(Field.SUGAR)!! > num(Field.CARBS)!! + 0.5 ->
            "Total sugar can't be more than carbohydrate."
        num(Field.SAT_FAT) != null && num(Field.TOTAL_FAT) != null && num(Field.SAT_FAT)!! > num(Field.TOTAL_FAT)!! + 0.5 ->
            "Saturated fat can't be more than total fat."
        num(Field.TRANS_FAT) != null && num(Field.TOTAL_FAT) != null && num(Field.TRANS_FAT)!! > num(Field.TOTAL_FAT)!! + 0.5 ->
            "Trans fat can't be more than total fat."
        else -> null
    }
    val canSave = name.trim().length >= 2 && invalid.isEmpty() && crossError == null && (ingredients.isNotBlank() || numbers.any { it != null }) && !busy

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        TopBar("Read the label", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text("Photograph the nutrition table, then the ingredient list. It's read on your phone.")
            Gap(12.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { if (hasCamera(context)) takePhoto() else permission.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.weight(1f).height(52.dp), enabled = !busy,
                ) { Text("Take photo") }
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f).height(52.dp), enabled = !busy,
                ) { Text("Choose photo") }
            }
            if (busy) { Gap(8.dp); LinearProgressIndicator(Modifier.fillMaxWidth()) }
            status?.let { Gap(8.dp); Text(it, style = MaterialTheme.typography.titleSmall) }

            SectionTitle("Check the details")
            OutlinedTextField(name, { name = it.take(120) }, label = { Text("Product name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("label-name"))
            OutlinedTextField(brand, { brand = it.take(80) }, label = { Text("Brand (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("label-brand"))
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("This is a drink", Modifier.weight(1f))
                Switch(drink, { drink = it })
            }
            OutlinedTextField(ingredients, { ingredients = it.take(3000) }, label = { Text("Ingredients, as printed") }, minLines = 3, modifier = Modifier.fillMaxWidth().testTag("label-ingredients"))

            SectionTitle("Numbers", if (drink) "per 100 ml" else "per 100 g")
            Text("Use the per-100 column, not per serving. Leave blank if the pack doesn't say.", style = MaterialTheme.typography.bodySmall)
            Gap(6.dp)
            Field.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { f ->
                        OutlinedTextField(
                            value = values[f.ordinal],
                            onValueChange = { new -> values = values.toMutableList().also { it[f.ordinal] = new.take(8) } },
                            label = { Text(f.label) }, singleLine = true, isError = f.ordinal in invalid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).testTag("label-${f.name.lowercase()}"),
                        )
                    }
                    if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                }
            }

            crossError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            if (model.canShare && Barcode.isValidGtin(barcode)) {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(share, { share = it })
                    Text("Send to Asli to help others (reviewed before it appears)", style = MaterialTheme.typography.bodySmall)
                }
            }
            Gap(16.dp)
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        val old = base
                        val old_n = old?.nutrients ?: Nutrients()
                        fun v(f: Field) = numbers[f.ordinal]
                        val edited = ingredients.trim() != old?.ingredientsText
                        val product = Product(
                            barcode = barcode,
                            name = name.trim(),
                            brand = brand.trim(),
                            quantity = old?.quantity.orEmpty(),
                            imageUrl = old?.imageUrl,
                            categories = old?.categories.orEmpty().filterNot { !drink && it == "en:beverages" }
                                .let { if (drink && (old == null || !Scoring.isDrink(old))) it + "en:beverages" else it },
                            ingredientsText = ingredients.trim(),
                            additiveCodes = if (edited) Additives.extractCodes(ingredients) else old.additiveCodes,
                            allergens = if (edited) emptyList() else old.allergens,
                            nutrients = old_n.copy(
                                energyKcal = v(Field.ENERGY), sugarG = v(Field.SUGAR), satFatG = v(Field.SAT_FAT), sodiumMg = v(Field.SODIUM),
                                totalFatG = v(Field.TOTAL_FAT), transFatG = v(Field.TRANS_FAT), carbsG = v(Field.CARBS),
                                proteinG = v(Field.PROTEIN), fibreG = v(Field.FIBRE),
                            ),
                            novaGroup = old?.novaGroup,
                            source = "Your label scan",
                        )
                        val sent = model.saveLabel(product, share)
                        if (sent == true) android.widget.Toast.makeText(context, "Sent to Asli for review.", android.widget.Toast.LENGTH_SHORT).show()
                        if (sent == false) android.widget.Toast.makeText(context, "Saved on your phone. Couldn't send it just now.", android.widget.Toast.LENGTH_LONG).show()
                        onSaved()
                    }
                },
                enabled = canSave, modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Show my result") }
            if (!canSave && !busy && crossError == null) Text("Add a name (at least 2 letters) and at least the ingredients or a number.", style = MaterialTheme.typography.bodySmall)
            Gap(32.dp)
        }
    }
}
