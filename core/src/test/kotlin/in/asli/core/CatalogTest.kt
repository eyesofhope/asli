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
        }
        File("build/catalog-report.txt").writeText(report)
        scored.forEach { (p, a) ->
            if (a.verdict == Verdict.GOOD) assertTrue(p.name, a.missing.isEmpty() && a.highWarnings.isEmpty())
        }
    }
}
