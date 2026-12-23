package `in`.asli.core

import java.io.File
import java.util.zip.GZIPInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertTrue
import org.junit.Test

/** Runs the real bundled catalogue through parsing and scoring. */
class CatalogTest {
    @Test fun everyBundledProductScoresSafely() {
        val text = GZIPInputStream(File("../app/src/main/assets/catalog.bin").inputStream()).bufferedReader().use { it.readText() }
        val products = Json.parseToJsonElement(text).jsonArray.mapNotNull { OffJson.parse(it.jsonObject) }
        val scored = products.map { it to Scoring.assess(it) }
        assertTrue(products.size > 2000)
        val report = buildString {
            appendLine("products ${products.size}")
            appendLine(scored.groupingBy { it.second.verdict }.eachCount())
            appendLine("good without ingredients ${scored.count { it.second.verdict == Verdict.GOOD && it.first.ingredientsText.isBlank() }}")
            for (code in listOf("8901058000290", "8901058017687", "8901719134845", "7622202334009", "5449000000996")) {
                scored.firstOrNull { it.first.barcode == code }?.let { (p, a) ->
                    appendLine("${p.name}: ${a.verdict} ${a.score} high=${a.highWarnings} missing=${a.missing}")
                }
            }
            appendLine("top good: " + scored.filter { it.second.verdict == Verdict.GOOD }.take(12).joinToString("; ") { "${it.first.name} ${it.second.score}" })
            appendLine("with categories ${products.count { it.categories.isNotEmpty() }}, drinks ${scored.count { it.second.isDrink }}")
            for (code in listOf("5449000000996", "8901719134845", "8901063162914", "8901764042300", "8901491001854")) {
                scored.firstOrNull { it.first.barcode == code }?.let { (p, a) ->
                    val alts = Alternatives.find(p, a.score, products)
                    appendLine("alternatives for ${p.name}: " + alts.joinToString("; ") { "${it.product.name} ${it.assessment.score}" })
                }
            }
        }
        File("build/catalog-report.txt").writeText(report)
        scored.forEach { (p, a) ->
            if (a.verdict == Verdict.GOOD) {
                assertTrue(p.name, a.missing.isEmpty() && a.highWarnings.isEmpty() && p.ingredientsText.isNotBlank())
            }
        }
        // Soft drinks in the snapshot must be judged on drink thresholds, and a sugary one can never rate Good or Okay.
        val sodaCategory = Regex("""(?i)^(en:)?(sodas?|colas?|soft-drinks?|carbonated-drinks?)$""")
        val colaName = Regex("""(?i)\b(coca[- ]?cola|cocacola|thums?\s*up|nimbooz|7up|sprite|fanta|pepsi|mirinda|limca)\b""")
        val softDrinks = scored.filter { (p, a) ->
            a.isDrink && (p.categories.any { sodaCategory.matches(it) } || colaName.containsMatchIn(p.name))
        }
        assertTrue("only ${softDrinks.size} soft drinks recognised", softDrinks.size >= 15)
        softDrinks.forEach { (p, a) ->
            val sugar = Scoring.sanitise(p).sugarG
            if (sugar != null && sugar > 5.0) {
                assertTrue("${p.name} sugar=$sugar score=${a.score} verdict=${a.verdict}", a.verdict != Verdict.GOOD && a.verdict != Verdict.OKAY)
            }
        }
        // Every soda/cola category must at least be treated as a drink.
        scored.filter { (p, _) -> p.categories.any { sodaCategory.matches(it) } }.forEach { (p, a) ->
            assertTrue("${p.name} categories=${p.categories}", a.isDrink)
        }
        // Categories are what make same-shelf alternatives possible; don't let the snapshot lose them again.
        assertTrue(products.count { it.categories.isNotEmpty() } > products.size / 2)
        val cola = scored.first { it.first.barcode == "5449000000996" }
        assertTrue(Alternatives.find(cola.first, cola.second.score, products).isNotEmpty())
    }
}
