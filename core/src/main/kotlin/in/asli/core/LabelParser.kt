package `in`.asli.core

/** A piece of recognised text with its position, as produced by on-device OCR. */
data class OcrLine(val text: String, val left: Int, val top: Int, val bottom: Int)

data class ParsedLabel(val nutrients: Nutrients, val ingredientsText: String)

/**
 * Turns OCR output from a pack photo into numbers and an ingredient list.
 * The result is always shown to the user to correct before it is scored.
 */
object LabelParser {
    /** OCR returns table columns as separate lines; join those sharing a visual row. */
    fun rows(lines: List<OcrLine>): List<String> {
        val groups = mutableListOf<MutableList<OcrLine>>()
        for (line in lines.sortedBy { it.top + it.bottom }) {
            val centre = (line.top + line.bottom) / 2
            val last = groups.lastOrNull()
            val head = last?.first()
            if (head != null && centre in head.top..head.bottom) last.add(line) else groups.add(mutableListOf(line))
        }
        return groups.map { g -> g.sortedBy { it.left }.joinToString(" ") { it.text } }
    }

    private val numberRegex = Regex("""(?<![\w.])<?\s*(\d+(?:[.,]\d+)?)\s*(kcal|kj|mg|mcg|µg|g|%)?""", RegexOption.IGNORE_CASE)

    private fun value(rows: List<String>, keyword: Regex, exclude: Regex? = null, preferUnit: String? = null): Pair<Double, String>? {
        for (row in rows) {
            val match = keyword.find(row) ?: continue
            if (exclude != null && exclude.containsMatchIn(row)) continue
            var tail = row.substring(match.range.last + 1)
            // "Sodium (mg) 320" carries the unit before the number.
            val headerUnit = Regex("""^\s*[\(\[]\s*(kcal|kj|mg|g)\s*(?:/[^\)\]]*)?[\)\]]""", RegexOption.IGNORE_CASE).find(tail)
            if (headerUnit != null) tail = tail.substring(headerUnit.range.last + 1)
            val numbers = numberRegex.findAll(tail).filter { it.groupValues[2] != "%" }.toList()
            val pick = numbers.firstOrNull { preferUnit != null && it.groupValues[2].equals(preferUnit, true) }
                ?: numbers.firstOrNull() ?: continue
            val number = pick.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
            val unit = pick.groupValues[2].lowercase().ifEmpty { headerUnit?.groupValues?.get(1)?.lowercase() ?: "" }
            return number to unit
        }
        return null
    }

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    fun nutrients(rows: List<String>): Nutrients {
        val energy = value(rows, rx("""energy( value)?|calories"""), preferUnit = "kcal")
        val sugar = value(rows, rx("""total\s+sugars?"""))
            ?: value(rows, rx("""\bsugars?\b"""), exclude = rx("""added|ingredient|free"""))
        val sodium = value(rows, rx("""\bsodium\b"""), exclude = rx("""benzoate|bicarbonate|ingredient|metabisul|nitrite"""))
        val salt = if (sodium == null) value(rows, rx("""^\s*salt\b""")) else null
        return Nutrients(
            energyKcal = energy?.let { (v, u) -> if (u == "kj") v / 4.184 else v },
            sugarG = sugar?.first,
            satFatG = value(rows, rx("""saturated(\s+fatty\s+acids?|\s+fat)?|\bsat\.?\s*fat"""), exclude = rx("""unsaturated"""))?.first,
            sodiumMg = sodium?.let { (v, u) -> if (u == "g") v * 1000 else v }
                ?: salt?.let { (v, u) -> if (u == "mg") v * 0.3934 else v * 393.4 },
            totalFatG = value(rows, rx("""total\s+fat|^\s*fat\b"""))?.first,
            transFatG = value(rows, rx("""trans(\s+fatty\s+acids?|\s+fat)?"""))?.first,
            carbsG = value(rows, rx("""carbohydrates?"""))?.first,
            proteinG = value(rows, rx("""\bprotein\b"""))?.first,
            fibreG = value(rows, rx("""(dietary\s+)?fib(re|er)"""))?.first,
        )
    }

    private val ingredientsStart = rx("""\bingredients?\s*(list)?\s*[:\-.]?""")
    private val ingredientsEnd = rx("""(nutrition(al)?\s+(information|facts|value)|allergen|contains\s+(wheat|milk|soy|nuts|gluten)|may\s+contain|best\s+before|manufactured|mfd\.?\s|mkt\.?\s|marketed|net\s+(wt|weight|qty|quantity)|fssai|lic\.?\s*no|storage|store\s+in|customer\s+care|m\.?r\.?p)""")

    fun ingredients(text: String): String {
        val flat = text.replace("-\n", "").replace('\n', ' ')
        val start = ingredientsStart.find(flat) ?: return ""
        val body = flat.substring(start.range.last + 1)
        val end = ingredientsEnd.find(body)?.range?.first ?: body.length
        return body.substring(0, end).replace(Regex("""\s+"""), " ").trim().trimEnd('.', ',', ':', '*').trim().take(2000)
    }

    fun parse(lines: List<OcrLine>, fullText: String): ParsedLabel =
        ParsedLabel(nutrients(rows(lines)), ingredients(fullText))
}
