package `in`.asli.core

/** Values are per 100 g (or 100 ml for drinks). null = not stated, which is different from zero. */
data class Nutrients(
    val energyKcal: Double? = null,
    val sugarG: Double? = null,
    val satFatG: Double? = null,
    val sodiumMg: Double? = null,
    val totalFatG: Double? = null,
    val transFatG: Double? = null,
    val carbsG: Double? = null,
    val proteinG: Double? = null,
    val fibreG: Double? = null,
)

data class Product(
    val barcode: String,
    val name: String,
    val brand: String = "",
    val quantity: String = "",
    val imageUrl: String? = null,
    val categories: List<String> = emptyList(),
    val ingredientsText: String = "",
    /** Codes such as "621", "150d". */
    val additiveCodes: List<String> = emptyList(),
    val allergens: List<String> = emptyList(),
    val nutrients: Nutrients = Nutrients(),
    val novaGroup: Int? = null,
    val source: String = "Open Food Facts",
)

enum class Nutrient(val label: String, val unit: String) {
    SUGAR("Sugar", "g"),
    SAT_FAT("Saturated fat", "g"),
    SODIUM("Sodium", "mg"),
}

enum class Level { LOW, MODERATE, HIGH }

data class NutrientReading(
    val nutrient: Nutrient,
    val value: Double,
    val level: Level,
    val highAbove: Double,
)

enum class Risk(val label: String) {
    HIGH("Avoid"),
    MODERATE("Caution"),
    LIMITED("Minor concern"),
    LOW("No known concern"),
    UNKNOWN("Not in our list"),
}

data class Additive(
    val code: String,
    val name: String,
    val role: String,
    val risk: Risk,
    val note: String,
    val source: String = "",
)

enum class Verdict(val title: String, val summary: String) {
    GOOD("Good choice", "Nothing major to worry about at normal portions."),
    OKAY("Okay sometimes", "Fine now and then. Check the points below."),
    LIMIT("Limit this", "Keep it occasional and keep portions small."),
    AVOID("Best avoided", "Several serious concerns for regular eating."),
    UNKNOWN("Not enough data", "We won't call a product good when key numbers or the ingredient list are missing. Scan the label to complete it."),
    NOT_RATED("Cooking ingredient", "Salt, sugar, oil and ghee aren't scored. What matters is how much you use."),
}

/** One line of the score's working, so a user can trace every point. */
data class ScoreLine(val label: String, val points: Int, val detail: String)

data class Assessment(
    val score: Int?,
    val verdict: Verdict,
    val isDrink: Boolean,
    val readings: List<NutrientReading>,
    val additives: List<Additive>,
    val breakdown: List<ScoreLine>,
    val capReason: String?,
    val claimChecks: List<ClaimCheck>,
    val hiddenSugars: List<String>,
    val missing: List<String>,
    val dataWarnings: List<String>,
    val sugarTeaspoonsPer100: Double?,
) {
    val highWarnings: List<Nutrient> get() = readings.filter { it.level == Level.HIGH }.map { it.nutrient }
}

data class ClaimCheck(val claim: String, val finding: String)
