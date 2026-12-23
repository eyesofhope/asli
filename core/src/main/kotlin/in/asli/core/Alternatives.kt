package `in`.asli.core

data class Alternative(val product: Product, val assessment: Assessment)

object Alternatives {
    private val tooBroad = setOf(
        "plant-based-foods-and-beverages", "plant-based-foods", "snacks", "sweet-snacks", "salty-snacks", "beverages",
        "dairies", "foods", "groceries", "cereals-and-potatoes", "fermented-foods", "condiments", "spreads",
    )

    /** Better-scoring products from the same narrowest category that has any. */
    fun find(target: Product, score: Int?, pool: Collection<Product>, limit: Int = 4): List<Alternative> {
        if (score == null) return emptyList()
        val targetIsDrink = Scoring.isDrink(target)
        for (category in target.categories.asReversed()) {
            if (category.substringAfter(':').lowercase() in tooBroad) continue
            val found = pool.asSequence()
                .filter { it.barcode != target.barcode && category in it.categories && Scoring.isDrink(it) == targetIsDrink }
                .map { Alternative(it, Scoring.assess(it)) }
                // Only products with full numbers and an ingredient list can be recommended.
                .filter { (p, a) -> a.score != null && a.score >= score + 10 && a.missing.isEmpty() && p.ingredientsText.isNotBlank() }
                .sortedByDescending { it.assessment.score }
                .distinctBy { it.product.name.lowercase() }
                .take(limit).toList()
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }
}
