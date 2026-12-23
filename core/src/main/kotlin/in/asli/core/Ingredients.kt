package `in`.asli.core

data class Ingredient(val text: String, val percent: Double?)

object Ingredients {
    private val percentRegex = Regex("""(\d{1,3}(?:\.\d+)?)\s*%""")

    /** Splits on top-level commas only, so "Spices (25.6%) (Onion, Coriander)" stays one entry. */
    fun split(text: String): List<Ingredient> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var depth = 0
        for (ch in text) {
            when (ch) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth = (depth - 1).coerceAtLeast(0)
            }
            if (depth == 0 && (ch == ',' || ch == ';')) {
                parts += current.toString(); current.clear()
            } else current.append(ch)
        }
        parts += current.toString()
        return parts.map { it.trim().trimEnd('.').trim() }.filter { it.isNotEmpty() }
            .map { Ingredient(it, percentRegex.find(it)?.groupValues?.get(1)?.toDoubleOrNull()) }
    }

    private val sugarNames = listOf(
        "Invert syrup" to Regex("""(?i)invert(ed)?\s+(sugar\s+)?syrup"""),
        "Liquid glucose" to Regex("""(?i)liquid\s+glucose|glucose\s+syrup"""),
        "Dextrose" to Regex("""(?i)\bdextrose\b"""),
        "Fructose" to Regex("""(?i)\bfructose\b|corn\s+syrup"""),
        "Maltodextrin" to Regex("""(?i)malto\s?dextrin"""),
        "Jaggery" to Regex("""(?i)\bjaggery\b|\bgur\b"""),
        "Honey" to Regex("""(?i)\bhoney\b"""),
        "Malt extract" to Regex("""(?i)malt(ed)?\s+(barley\s+)?extract"""),
        "Fruit juice concentrate" to Regex("""(?i)juice\s+concentrate|concentrated\s+[a-z]+\s+juice"""),
    )
    private val plainSugar = Regex("""(?i)\bsugar\b(?![\s-]*(free|cane\s+fib))""")
    private val negatedSugar = Regex("""(?i)(no|without)\s+added\s+sugar""")

    /** Every distinct name under which sugar appears in the list. */
    fun sugarAliases(text: String): List<String> {
        var rest = text.replace(negatedSugar, " ")
        val out = mutableListOf<String>()
        for ((label, regex) in sugarNames) {
            if (regex.containsMatchIn(rest)) { out += label; rest = rest.replace(regex, " ") }
        }
        if (plainSugar.containsMatchIn(rest)) out.add(0, "Sugar")
        return out
    }

    private val allergenPatterns = linkedMapOf(
        "gluten" to Regex("""(?i)\b(wheat|maida|atta|barley|rye|oats?|sooji|semolina|rava|gluten)\b"""),
        "milk" to Regex("""(?i)\b(milk|whey|casein(ate)?|butter(?!fly)|ghee|cheese|curd|paneer|cream|lactose)\b"""),
        "soy" to Regex("""(?i)\b(soy|soya|soybean)\b"""),
        "peanut" to Regex("""(?i)\b(peanuts?|groundnuts?)\b"""),
        "tree nuts" to Regex("""(?i)\b(almonds?|badam|cashews?|kaju|walnuts?|pistachios?|pista|hazelnuts?)\b"""),
        "egg" to Regex("""(?i)\b(eggs?|albumen)\b"""),
        "fish" to Regex("""(?i)\b(fish|prawn|shrimp|crab)\b"""),
        "sesame" to Regex("""(?i)\b(sesame|til)\b"""),
        "mustard" to Regex("""(?i)\b(mustard|sarson)\b"""),
    )

    fun allergens(product: Product): Set<String> {
        val fromText = allergenPatterns.filterValues { it.containsMatchIn(product.ingredientsText) }.keys
        val fromTags = product.allergens.map {
            when (val tag = it.substringAfter(':').lowercase()) {
                "soybeans" -> "soy"
                "peanuts" -> "peanut"
                "nuts" -> "tree nuts"
                "eggs" -> "egg"
                "sesame-seeds" -> "sesame"
                else -> tag
            }
        }
        return (fromText + fromTags).toSet()
    }
}
