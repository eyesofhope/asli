package `in`.asli.core

import kotlin.math.roundToInt

/**
 * Deterministic, on-device scoring. Thresholds are PROVISIONAL until FSSAI notifies its
 * front-of-pack limits (Supreme Court judgment of 26 November 2026 asks for total sugar,
 * saturated fat and salt).
 *  - Solids "high": 21 g sugar, 5 g saturated fat, 450 mg sodium (FSSAI 2022 draft, as cited in that judgment).
 *  - Drinks "high": 5 g sugar, 3 g saturated fat, 100 mg sodium (Chile, Law 20.606 final limits).
 */
object Scoring {
    private data class Band(val moderateAbove: Double, val highAbove: Double, val maxPoints: Int)

    private fun band(nutrient: Nutrient, drink: Boolean) = when (nutrient) {
        Nutrient.SUGAR -> if (drink) Band(2.5, 5.0, 40) else Band(5.0, 21.0, 35)
        Nutrient.SAT_FAT -> if (drink) Band(0.75, 3.0, 25) else Band(1.5, 5.0, 25)
        Nutrient.SODIUM -> if (drink) Band(50.0, 100.0, 20) else Band(120.0, 450.0, 25)
    }

    // Categories that describe a ready-to-drink beverage specifically (not the generic "beverages" bucket).
    private val specificDrinkTags = setOf(
        "soft-drinks", "sodas", "colas", "carbonated-drinks", "juices", "juice", "fruit-juices", "vegetable-juices", "nectars",
        "waters", "mineral-waters", "spring-waters", "drinking-water", "drinking-waters", "sparkling-waters",
        "flavoured-waters", "flavored-waters", "coconut-waters", "coconut-water", "lassi", "buttermilk", "chaas",
        "smoothies", "smoothie", "yogurt-drinks", "yoghurt-drinks", "energy-drinks", "sports-drinks", "isotonic-drinks",
        "iced-teas", "iced-tea", "milks", "milk", "flavoured-milks", "flavored-milks", "plant-based-milks", "almond-milk",
        "soy-milk", "soya-milk", "oat-milk", "rice-milk", "chocolate-milks", "coffee-drinks", "tea-drinks",
    )
    private val specificDrinkWords = setOf(
        "soda", "sodas", "cola", "colas", "juice", "juices", "nectar", "nectars", "smoothie", "smoothies", "lassi",
        "chaas", "buttermilk", "milkshake", "milkshakes",
    )
    private val drinkSuffixes = listOf("-drink", "-drinks", "-beverage", "-beverages", "-juice", "-juices", "-soda", "-sodas", "-nectar", "-nectars")
    private val genericDrinkWords = setOf("beverage", "beverages", "drink", "drinks")
    // Parent buckets on Open Food Facts that say nothing about whether the pack is a drink.
    private val genericTags = setOf(
        "plant-based-foods-and-beverages", "fruit-based-foods-and-beverages", "beverages-and-beverages-preparations",
        "milks-liquid-and-powder",
    )
    // Confectionery often carries stray "...and-drinks" tags; a chocolate egg is not a beverage.
    private val neverDrinkCategories = setOf(
        "confectioneries", "chocolate-candies", "candies", "chocolate-eggs", "easter-eggs", "biscuits-and-crackers",
    )
    // Sold as a powder, leaves or concentrate: never a ready-to-drink beverage.
    private val neverDrinkTags = setOf(
        "powder", "powdered-drinks", "beverage-powders", "drink-mixes", "instant-coffee", "teas-leaves", "tea-bags", "dried",
        "dehydrated-beverages", "dried-products-to-be-rehydrated", "dried-products",
    )
    // Instant/preparation/concentrate tags: only a specific beverage category or a clear soft-drink name overrides them.
    private val preparationTags = setOf(
        "beverage-preparations", "instant-beverages", "concentrates",
        "fruit-juice-concentrates", "lemon-juice-concentrates",
    )
    // Sold as a syrup or sharbat: a concentrate, unless the name is plainly a soft drink.
    private val syrupTags = setOf("syrups", "syrup", "cordial", "cordials", "squashes", "squash", "sharbat")
    private val strongDrinkNames = Regex("""(?i)\b(cola|soda|soft\s+drink|carbonated|lemonade|thums?\s*up|7up|nimbooz|sprite|fanta|pepsi|mirinda|limca)\b""")
    // Fallback only when a product has no usable category tags.
    private val drinkNames = Regex(
        """(?i)\b(cola|soda|soft\s+drink|carbonated(?:\s+drink)?|juice|nectar|mineral\s+water|drinking\s+water|spring\s+water|coconut\s+water|lassi|chaas|buttermilk|smoothie|energy\s+drink|iced\s+tea|lemonade|sharbat)\b"""
    )
    private val notDrinkNames = Regex("""(?i)\b(powder|mix|concentrate|syrup|cordial|squash|sharbat|baking|cake|biscuit|rusk|chocolate|bar)\b""")
    private val milkNames = Regex("""(?i)^\s*(milk|toned\s+milk|double\s+toned\s+milk|full\s+cream\s+milk|skimmed\s+milk|pasteurised\s+milk|uht\s+milk)\s*$""")
    private val cookingCategories = setOf("salts", "sugars", "vegetable-oils", "cooking-oils", "ghee", "edible-oils", "mustard-oils", "sunflower-oils", "honeys", "jaggery")
    private val cookingNames = Regex("""(?i)\b((iodi[sz]ed|rock|table)\s+salt|tata salt|(cooking|mustard|sunflower|groundnut|refined|coconut|olive|soybean|rice bran)\s+oil|desi ghee|cow ghee|pure ghee)\b""")

    private fun tagWords(tag: String) = tag.split('-', ' ', '_').filter { it.isNotEmpty() }

    fun isDrink(p: Product): Boolean {
        val tags = p.categories.map { it.substringAfter(':').trim().lowercase() }.filter { it.isNotEmpty() && it !in genericTags }
        if (tags.any { t -> t in neverDrinkCategories || t in neverDrinkTags || tagWords(t).any { it == "powder" || it == "powders" } }) return false
        val words = tags.flatMap(::tagWords)
        val specific = tags.any { it in specificDrinkTags } || words.any { it in specificDrinkWords }
        val drinkish = specific || tags.any { t -> drinkSuffixes.any { t.endsWith(it) } } || words.any { it in genericDrinkWords }
        val strongName = strongDrinkNames.containsMatchIn(p.name) && !notDrinkNames.containsMatchIn(p.name)
        if (tags.any { it in preparationTags }) return specific || strongName
        if (tags.any { it in syrupTags }) return (specific || strongName) && !notDrinkNames.containsMatchIn(p.name)
        if (drinkish) return true
        if (tags.isNotEmpty()) return false
        if (notDrinkNames.containsMatchIn(p.name)) return false
        return drinkNames.containsMatchIn(p.name) || milkNames.matches(p.name)
    }

    fun isCookingIngredient(p: Product): Boolean {
        val tags = p.categories.map { it.substringAfter(':').lowercase() }
        return tags.any { it in cookingCategories } || cookingNames.containsMatchIn(p.name)
    }

    private val saltInList = Regex("""(?i)\b(iodi[sz]ed salt|lodized salt|rock salt|salt)\b""")

    /** A date or punctuation typed into the ingredients field isn't an ingredient list. */
    private val ingredientLetters = Regex("""[aeiou]""", RegexOption.IGNORE_CASE)
    fun hasIngredients(p: Product): Boolean = ingredientLetters.containsMatchIn(p.ingredientsText)

    /** Drops values that cannot be true, so a database typo never becomes advice. */
    fun sanitise(p: Product, warnings: MutableList<String> = mutableListOf()): Nutrients {
        var n = p.nutrients
        val cooking = isCookingIngredient(p)
        fun bad(what: String) { warnings += "The listed $what looks wrong, so we ignored it. Check the pack." }
        fun grams(v: Double?, what: String): Double? = v?.let { if (it < 0 || it > 100) { bad(what); null } else it }

        n = n.copy(
            sugarG = grams(n.sugarG, "sugar"), satFatG = grams(n.satFatG, "saturated fat"),
            totalFatG = grams(n.totalFatG, "fat"), transFatG = grams(n.transFatG, "trans fat"),
            carbsG = grams(n.carbsG, "carbohydrate"), proteinG = grams(n.proteinG, "protein"),
            fibreG = grams(n.fibreG, "fibre"),
        )
        n.sodiumMg?.let { if (it < 0 || it > if (cooking) 40_000.0 else 10_000.0) { bad("sodium"); n = n.copy(sodiumMg = null) } }
        n.energyKcal?.let { if (it < 0 || it > 910) { bad("energy"); n = n.copy(energyKcal = null) } }
        val (fat, sat) = n.totalFatG to n.satFatG
        if (fat != null && sat != null && sat > fat + 0.5) { bad("saturated fat"); n = n.copy(satFatG = null) }
        val (carbs, sugar) = n.carbsG to n.sugarG
        if (carbs != null && sugar != null && sugar > carbs + 0.5) { bad("sugar"); n = n.copy(sugarG = null) }
        // A zero that contradicts the ingredient list is a blank someone typed as 0.
        if (n.sodiumMg == 0.0 && saltInList.containsMatchIn(p.ingredientsText)) n = n.copy(sodiumMg = null)
        if (n.sugarG == 0.0 && Ingredients.sugarAliases(p.ingredientsText).contains("Sugar")) n = n.copy(sugarG = null)
        return n
    }

    private val hydrogenatedWords = Regex("""(?i)(partially\s+)?hydrogenated|vanaspati""")

    fun assess(product: Product): Assessment {
        val warnings = mutableListOf<String>()
        val n = sanitise(product, warnings)
        val p = product.copy(nutrients = n)
        val drink = isDrink(p)
        val additives = (p.additiveCodes.map(Additives::canonical) + Additives.extractCodes(p.ingredientsText))
            .distinct().map(Additives::lookup).sortedBy { it.risk.ordinal }

        val values = mapOf(Nutrient.SUGAR to n.sugarG, Nutrient.SAT_FAT to n.satFatG, Nutrient.SODIUM to n.sodiumMg)
        val readings = values.mapNotNull { (nutrient, value) ->
            value?.let {
                val b = band(nutrient, drink)
                val level = when {
                    it > b.highAbove -> Level.HIGH
                    it > b.moderateAbove -> Level.MODERATE
                    else -> Level.LOW
                }
                NutrientReading(nutrient, it, level, b.highAbove)
            }
        }
        val lines = mutableListOf<ScoreLine>()
        for (r in readings) {
            val b = band(r.nutrient, drink)
            val points = penalty(r.value, b)
            if (points > 0) lines += ScoreLine(r.nutrient.label, -points, "${fmt(r.value)} ${r.nutrient.unit} per 100 ${if (drink) "ml" else "g"}")
        }
        if (!drink) n.energyKcal?.let {
            val points = (((it - 250) / 250).coerceIn(0.0, 1.0) * 8).roundToInt()
            if (points > 0) lines += ScoreLine("Energy dense", -points, "${fmt(it)} kcal per 100 g")
        }
        val transFat = n.transFatG?.takeIf { it > 0.2 }
        val trans = transFat != null
        if (transFat != null) lines += ScoreLine("Trans fat", -15, "${fmt(transFat)} g per 100")
        val hydrogenated = hydrogenatedWords.containsMatchIn(p.ingredientsText)
        if (hydrogenated && !trans) lines += ScoreLine("Hydrogenated fat", -10, "Listed in ingredients")

        val additivePenalty = additives.sumOf { when (it.risk) { Risk.HIGH -> 15L; Risk.MODERATE -> 6L; Risk.LIMITED -> 2L; else -> 0L } }.toInt().coerceAtMost(30)
        if (additivePenalty > 0) {
            val count = additives.count { it.risk != Risk.LOW && it.risk != Risk.UNKNOWN }
            lines += ScoreLine("Additives", -additivePenalty, "$count of concern")
        }
        if (p.novaGroup == 4) lines += ScoreLine("Ultra-processed", -8, "NOVA group 4")
        n.fibreG?.let { val pts = ((it / 6).coerceAtMost(1.0) * 6).roundToInt(); if (pts >= 2) lines += ScoreLine("Fibre", pts, "${fmt(it)} g per 100") }
        n.proteinG?.let { val pts = ((it / 12).coerceAtMost(1.0) * 6).roundToInt(); if (pts >= 2) lines += ScoreLine("Protein", pts, "${fmt(it)} g per 100") }

        val highs = readings.count { it.level == Level.HIGH }
        val caps = buildList {
            if (highs >= 2) add(34 to "Capped: high in $highs nutrients of concern")
            if (highs == 1) add(49 to "Capped: high in ${readings.first { it.level == Level.HIGH }.nutrient.label.lowercase()}")
            if (trans) add(34 to "Capped: contains trans fat")
            if (additives.any { it.risk == Risk.HIGH }) add(49 to "Capped: contains an additive banned or withdrawn somewhere")
            if (p.novaGroup == 4) add(74 to "Capped: ultra-processed food can't rate as Good")
        }
        val raw = (100 + lines.sumOf { it.points }).coerceIn(0, 100)
        val cap = caps.minByOrNull { it.first }
        val score = cap?.let { raw.coerceAtMost(it.first) } ?: raw

        val missing = values.filterValues { it == null }.keys.map { it.label.lowercase() } +
            if (!hasIngredients(p)) listOf("ingredients") else emptyList()
        val cooking = isCookingIngredient(p)
        // Missing data can only make a product worse, so a bad verdict still stands; a good one can't.
        val unknown = missing.isNotEmpty() && highs == 0 && !trans
        val verdict = when {
            cooking -> Verdict.NOT_RATED
            unknown -> Verdict.UNKNOWN
            score >= 75 -> Verdict.GOOD
            score >= 50 -> Verdict.OKAY
            score >= 25 -> Verdict.LIMIT
            else -> Verdict.AVOID
        }
        val rated = verdict != Verdict.UNKNOWN && verdict != Verdict.NOT_RATED
        return Assessment(
            score = if (rated) score else null,
            verdict = verdict,
            isDrink = drink,
            readings = readings,
            additives = additives,
            breakdown = if (rated) lines else emptyList(),
            capReason = if (rated && cap != null && raw > cap.first) cap.second else null,
            claimChecks = Claims.check(p),
            hiddenSugars = Ingredients.sugarAliases(p.ingredientsText),
            missing = missing,
            dataWarnings = warnings.distinct(),
            sugarTeaspoonsPer100 = n.sugarG?.let { it / 4.2 },
        )
    }

    /** 0 up to the moderate line, 60% of the maximum at the high line, full marks off at twice the high line. */
    private fun penalty(v: Double, b: Band): Int {
        val points = when {
            v <= b.moderateAbove -> 0.0
            v <= b.highAbove -> 0.6 * b.maxPoints * (v - b.moderateAbove) / (b.highAbove - b.moderateAbove)
            else -> b.maxPoints * (0.6 + 0.4 * ((v - b.highAbove) / b.highAbove).coerceAtMost(1.0))
        }
        return points.roundToInt()
    }

    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(java.util.Locale.US, v)
}
