package `in`.asli.core

enum class Concern(val label: String, val group: String) {
    DIABETES("Diabetes", "Health"),
    BLOOD_PRESSURE("High blood pressure", "Health"),
    HEART("Heart / cholesterol", "Health"),
    CHILD("Buying for a child", "Health"),
    PREGNANCY("Pregnancy", "Health"),
    GLUTEN("Gluten", "Allergy"),
    MILK("Milk", "Allergy"),
    NUTS("Peanut / tree nuts", "Allergy"),
    SOY("Soy", "Allergy"),
    VEGETARIAN("Vegetarian", "Diet"),
    JAIN("Jain", "Diet"),
}

data class PersonalAlert(val concern: Concern, val message: String)

/** Personal alerts sit on top of the score; they never change it, so scores stay comparable. */
object Profile {
    private val nonVeg = Regex("""(?i)\b(chicken|meat|mutton|fish|prawn|shrimp|egg|eggs|gelatine?|lard|carmine|cochineal)\b""")
    private val notJain = Regex("""(?i)\b(onions?|garlic|potato(es)?|carrot|beetroot|radish|honey)\b""")
    private val caffeine = Regex("""(?i)\b(caffeine|guarana|coffee)\b""")

    private val allergenConcerns = setOf(Concern.GLUTEN, Concern.MILK, Concern.NUTS, Concern.SOY)
    private val colourCodes = setOf("102", "104", "110", "122", "124", "129")

    fun alerts(product: Product, a: Assessment, concerns: Set<Concern>): List<PersonalAlert> {
        if (concerns.isEmpty()) return emptyList()
        val text = product.ingredientsText
        // Allergen scanning is the costly part, so only do it when an allergy concern is set.
        val allergens by lazy { if (concerns.any { it in allergenConcerns }) Ingredients.allergens(product) else emptySet() }
        val codes by lazy { a.additives.map { it.code }.toSet() }
        val sweeteners by lazy { a.additives.filter { it.role == "Sweetener" } }
        fun level(n: Nutrient) = a.readings.firstOrNull { it.nutrient == n }?.level
        val out = mutableListOf<PersonalAlert>()
        fun add(c: Concern, m: String) { out += PersonalAlert(c, m) }

        for (c in concerns.sortedBy { it.ordinal }) when (c) {
            Concern.DIABETES -> when {
                level(Nutrient.SUGAR) == Level.HIGH -> add(c, "High in sugar. This can spike blood glucose.")
                a.hiddenSugars.isNotEmpty() -> add(c, "Contains ${a.hiddenSugars.joinToString().lowercase()}.")
            }
            Concern.BLOOD_PRESSURE -> if (level(Nutrient.SODIUM).let { it != null && it != Level.LOW }) add(c, "Sodium adds up quickly with this.")
            Concern.HEART -> if (level(Nutrient.SAT_FAT) == Level.HIGH || (product.nutrients.transFatG ?: 0.0) > 0.2) add(c, "High in saturated or trans fat.")
            Concern.CHILD -> {
                if (codes.intersect(colourCodes).isNotEmpty()) add(c, "Has colours that carry a child-attention warning in the EU.")
                if (caffeine.containsMatchIn(text)) add(c, "Contains caffeine.")
                if (sweeteners.isNotEmpty()) add(c, "Uses artificial or intense sweeteners.")
                if (level(Nutrient.SUGAR) == Level.HIGH) add(c, "A lot of sugar for a child.")
            }
            Concern.PREGNANCY -> {
                if (caffeine.containsMatchIn(text)) add(c, "Contains caffeine; keep your daily total low.")
                if (sweeteners.isNotEmpty()) add(c, "Uses sweeteners; ask your doctor about regular use.")
            }
            Concern.GLUTEN -> if ("gluten" in allergens) add(c, "Contains or may contain gluten.")
            Concern.MILK -> if ("milk" in allergens) add(c, "Contains or may contain milk.")
            Concern.NUTS -> if ("peanut" in allergens || "tree nuts" in allergens) add(c, "Contains or may contain nuts.")
            Concern.SOY -> if ("soy" in allergens) add(c, "Contains or may contain soy.")
            Concern.VEGETARIAN -> if (nonVeg.containsMatchIn(text) || "120" in codes) add(c, "Lists a non-vegetarian ingredient.")
            Concern.JAIN -> {
                val hit = notJain.findAll(text).map { it.value.lowercase() }.distinct().toList()
                if (nonVeg.containsMatchIn(text)) add(c, "Lists a non-vegetarian ingredient.")
                if (hit.isNotEmpty()) add(c, "Lists ${hit.joinToString()}.")
            }
        }
        if (text.isBlank() && concerns.any { it.group != "Health" }) {
            out.add(0, PersonalAlert(concerns.first { it.group != "Health" }, "No ingredient list here, so we can't check allergies or diet. Read the pack."))
        }
        return out
    }
}
