package `in`.asli.core

/**
 * Compares what the product's name promises with what its ingredient list says.
 * Findings are statements of fact about the label, never accusations.
 */
object Claims {
    private val refinedFlour = Regex("""(?i)\bmaida\b|refined\s+(wheat\s+)?flour""")
    private val wholeWheat = Regex("""(?i)\batta\b|whole[\s-]*(wheat|meal)""")
    private val palm = Regex("""(?i)\bpalm(olein| oil| fat| kernel)?\b|palmolein""")

    // name in title -> pattern for the same thing in the ingredient list
    private val heroes = listOf(
        "Oats" to """oats?""", "Ragi" to """ragi|finger millet""", "Millet" to """millets?|jowar|bajra|ragi""",
        "Almond" to """almonds?|badam""", "Badam" to """almonds?|badam""", "Cashew" to """cashews?|kaju""",
        "Honey" to """honey""", "Mango" to """mango""", "Orange" to """orange""", "Apple" to """apple""",
        "Strawberry" to """strawberr(y|ies)""", "Fruit" to """fruit|mango|apple|orange|guava|litchi|pineapple|grape""",
        "Cocoa" to """cocoa""", "Chocolate" to """cocoa|chocolate""", "Kesar" to """kesar|saffron""",
    )

    fun check(product: Product): List<ClaimCheck> {
        val title = product.name.lowercase()
        val items = Ingredients.split(product.ingredientsText)
        if (items.isEmpty()) return emptyList()
        val all = product.ingredientsText
        val n = product.nutrients
        val out = mutableListOf<ClaimCheck>()
        fun has(vararg words: String) = words.any { Regex("""(?i)(?<![a-z])${Regex.escape(it)}(?![a-z])""").containsMatchIn(title) }

        val refinedAt = items.indexOfFirst { refinedFlour.containsMatchIn(it.text) }
        val wholeAt = items.indexOfFirst { wholeWheat.containsMatchIn(it.text) }
        if (has("atta", "whole wheat") && refinedAt >= 0 && (wholeAt < 0 || refinedAt < wholeAt)) {
            out += ClaimCheck("Name says atta / whole wheat", "Refined flour (maida) is listed ahead of any whole wheat.")
        }
        if (has("multigrain", "multi grain", "multi-grain", "digestive", "oats", "ragi", "millet") && refinedAt == 0) {
            out += ClaimCheck("Sounds wholesome", "The first and largest ingredient is refined flour (maida).")
        }

        for ((hero, pattern) in heroes) {
            if (!has(hero.lowercase())) continue
            val match = Regex("""(?i)(?<![a-z])($pattern)(?![a-z])[^,()%]{0,30}[\(\[]?\s*(\d{1,2}(?:\.\d+)?)\s*%""").find(all) ?: continue
            val percent = match.groupValues.last().toDoubleOrNull() ?: continue
            if (percent < 25) {
                out += ClaimCheck("“$hero” in the name", "The label declares only ${fmt(percent)}% ${match.groupValues[1].lowercase()}.")
                break
            }
        }

        val sugars = Ingredients.sugarAliases(all)
        val sweeteners = (product.additiveCodes + Additives.extractCodes(all)).map(Additives::lookup).filter { it.role == "Sweetener" }.distinct()
        if (has("no added sugar", "sugar free", "sugarfree", "sugar-free", "zero sugar")) {
            val parts = buildList {
                if (sugars.isNotEmpty()) add("it lists ${sugars.joinToString().lowercase()}")
                if (sweeteners.isNotEmpty()) add("it uses sweetener (${sweeteners.joinToString { it.name.lowercase() }})")
                n.sugarG?.takeIf { it > 5 }?.let { add("it still has ${fmt(it)} g sugar per 100") }
            }
            if (parts.isNotEmpty()) out += ClaimCheck("Sugar claim", parts.joinToString("; ").replaceFirstChar { it.uppercase() } + ".")
        }
        if (has("protein")) n.proteinG?.takeIf { it < 10 }?.let {
            out += ClaimCheck("Protein in the name", "It has ${fmt(it)} g protein per 100, which is modest.")
        }
        if (has("digestive", "diet", "lite", "light", "healthy", "heart", "fit")) {
            val concerns = buildList {
                n.sugarG?.takeIf { it > 10 }?.let { add("${fmt(it)} g sugar") }
                n.satFatG?.takeIf { it > 5 }?.let { add("${fmt(it)} g saturated fat") }
                n.sodiumMg?.takeIf { it > 450 }?.let { add("${fmt(it)} mg sodium") }
            }
            if (concerns.isNotEmpty()) out += ClaimCheck("Health-sounding name", "Per 100 g it still has ${concerns.joinToString(", ")}.")
        }
        if (has("atta", "oats", "multigrain", "digestive", "healthy", "heart") && palm.containsMatchIn(all)) {
            out += ClaimCheck("Check the fat", "It is made with palm oil.")
        }
        if (sugars.size >= 3) out += ClaimCheck("Sugar by several names", "Sugar appears ${sugars.size} ways: ${sugars.joinToString().lowercase()}.")
        return out
    }

    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(java.util.Locale.US, v)
}
