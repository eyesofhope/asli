package `in`.asli.core

/** A supermarket shelf for browsing the bundled catalogue. */
enum class Shelf(val label: String) {
    BISCUITS("Biscuits"),
    DRINKS("Drinks"),
    CHIPS("Snacks & namkeen"),
    NOODLES("Noodles & pasta"),
    DAIRY("Dairy"),
    BREAKFAST("Breakfast"),
    HEALTH_DRINKS("Health & drink mixes"),
    SWEETS("Chocolates & sweets"),
    SAUCES("Sauces & spreads"),
    STAPLES("Atta, rice & dal"),
    COOKING("Oils, ghee & salt"),
}

/**
 * Turns the Open Food Facts snapshot into something that reads like a shop shelf:
 * hides junk and non-food entries, files each product under a shelf, picks the rails and ranks search matches.
 * Everything here is a statement about the catalogue entry, not a health claim.
 */
object Shop {
    private val nonFoodTags = setOf(
        "face", "face-care", "skin-care", "cleansers", "cleanser", "lip-balms", "lip-balm", "lip-care",
        "cosmetics", "cosmetic", "shampoos", "shampoo", "soaps", "soap", "toothpastes", "toothpaste",
        "detergents", "detergent", "household", "insecticides", "insecticide", "pet-foods", "pet-food",
        "medicines", "medicine", "pharmaceuticals", "pharma", "drugs", "drug", "laxatives", "laxative",
        "alcoholic-beverages", "beers", "beer", "craft-beers", "wines", "wine", "spirits", "spirit",
        "cigarettes", "cigarette", "tobacco", "body-lotion", "hair-care", "hair-oils", "deodorants",
        "perfumes", "sanitizer", "deodorant", "hygiene", "moisturizer", "open-beauty-facts",
    )
    private val nonFoodTagStarts = listOf(
        "face", "skin", "hair", "lip", "cosmetic", "medicine", "pharma", "alcoholic", "beer", "wine", "spirit",
        "cigarette", "tobacco", "pet-food", "non-food", "incorrect-product", "open-beauty",
    )
    private val nonFoodBrands = setOf("colgate", "nivea", "ponds", "lux", "dettol")
    private val nonFoodName = Regex(
        """(?i)\b(toothpaste|toothbrush|deodorant|body\s+wash|shampoo|conditioner|lip\s+balm|hand\s+sanitizer|sanitizer|soap|face\s+wash|face\s+gel|moisturi[sz]er|sunscreen|detergent|dishwash|floor\s+cleaner|toilet\s+cleaner|perfume|razor|diaper|nappy|medicine|tablets?|capsules?|vaseline|hajmola)\b"""
    )
    private val junkName = Regex("""(?i)^\s*(test|share bag|sample)\b""")
    private val barcodeName = Regex("""^\s*\d{8,}(\s|$)""")
    private val genericNames = setOf("food", "drink", "snack", "item", "product", "unnamed product")
    private val digitsOnly = Regex("""^[\d\s\-/]+$""")
    private val vowel = Regex("""[aeiou]""", RegexOption.IGNORE_CASE)
    private val alphaNum = Regex("""[a-z0-9]+""")

    private fun words(text: String): List<String> = alphaNum.findAll(text.lowercase()).map { it.value }.toList()

    /** True when the entry looks like a real, named food or drink pack worth showing in the shop. */
    fun listed(p: Product): Boolean {
        val name = p.name.trim()
        if (name.length < 3) return false
        if (digitsOnly.matches(name)) return false
        if (!vowel.containsMatchIn(name) && !name.any { it.isDigit() }) return false
        if (barcodeName.containsMatchIn(name)) return false
        if (junkName.containsMatchIn(name)) return false
        if (name.lowercase() in genericNames) return false
        if (nonFoodName.containsMatchIn(name)) return false
        val brand = p.brand.trim()
        if (brand.lowercase() in nonFoodBrands) return false
        if (brand.isNotEmpty() && digitsOnly.matches(brand)) return false
        return tagsOf(p).none { t -> t in nonFoodTags || nonFoodTagStarts.any { t.startsWith("$it-") } }
    }

    private fun tagsOf(p: Product): List<String> =
        p.categories.map { it.substringAfter(':').trim().lowercase().replace(' ', '-').replace('_', '-') }
            .filter { it.isNotEmpty() }

    private fun anyTag(tags: List<String>, words: List<String>) = tags.any { t -> words.any { w -> w in t } }
    private fun exactTag(tags: List<String>, names: Set<String>) = tags.any { it in names }

    private val cookingTags = setOf(
        "salts", "table-salts", "rock-salts", "sugars", "vegetable-oils", "cooking-oils", "ghee", "edible-oils",
        "mustard-oils", "sunflower-oils", "coconut-oils", "honeys", "jaggery", "olive-oils", "groundnut-oils",
        "rice-bran-oils", "soybean-oils",
    )
    private val cookingName = Regex(
        """(?i)\b((iodi[sz]ed|rock|table)\s+salt|tata salt|(cooking|mustard|sunflower|groundnut|refined|coconut|olive|soybean|rice bran|sesame|til)\s+oil|desi ghee|cow ghee|pure ghee)\b"""
    )
    private fun isCooking(tags: List<String>, hay: String) = exactTag(tags, cookingTags) || cookingName.containsMatchIn(hay)

    private val biscuitTags = setOf(
        "biscuits", "biscuits-and-crackers", "dry-biscuits", "filled-biscuits", "sweet-biscuits", "chocolate-biscuits",
        "rusks", "crackers-appetizers", "crackers", "cookies", "wafers",
    )
    private val cakeTags = setOf("cakes", "pastries", "chocolate-soft-cake")
    private val biscuitName = Regex(
        """(?i)\b(biscuit|biscuits|cookie|cookies|marie|bourbon|krackjack|rusk|toast|biscotti|good day|hide\s*&\s*seek|monaco|malkist|cream cracker)\b"""
    )
    private val notBiscuit = Regex("""(?i)chocolate\s*(bar|syrup)|ice cream""")
    private fun isBiscuit(p: Product, tags: List<String>, hay: String): Boolean {
        val name = p.name.lowercase()
        // Cakes and pastries belong with sweets even when they carry the parent "biscuits-and-cakes" tag.
        if (exactTag(tags, cakeTags) && !exactTag(tags, setOf("biscuits", "biscuits-and-crackers"))) return false
        if (anyTag(tags, listOf("indian-sweets", "mithai", "chocolate-candies", "chocolate-eggs"))) return false
        return exactTag(tags, setOf("biscuits")) || exactTag(tags, biscuitTags) || anyTag(tags, listOf("biscuits-and-cakes", "biscuit")) ||
            (biscuitName.containsMatchIn(hay) && !notBiscuit.containsMatchIn(name))
    }

    private val dairyTags = setOf(
        "dairies", "dairy", "cheeses", "cheese", "butters", "butter", "yogurts", "yogurt", "paneer", "curd",
        "curds", "creams", "milkfat", "butter-fat", "buttermilks", "lassi", "flavoured-milks", "flavored-milks",
        "chocolate-milks", "pasteurised-milks", "whole-milks", "toned-milks", "buffalo-milks", "dairy-drinks",
        "fermented-milk-products", "fermented-milk-drinks", "fermented-dairy-desserts", "dairy-desserts",
        "dairy-spreads", "double-toned-milks", "standardised-milks", "cow-milks", "skimmed-milks",
    )
    private val plantMilkWords = listOf("plant-based", "coconut", "almond", "soy", "soya", "oat", "rice", "peanut", "cashew")
    private val plantMilkName = Regex("""(?i)\b(almond|coconut|soy|soya|oat|rice|cashew|peanut|plant)\s+(based\s+)?milk\b""")
    private val dairyName = Regex("""(?i)\b(milk|butter|cheese|paneer|curd|dahi|yogurt|yoghurt|cream|lassi|buttermilk|chaas)\b""")
    private val notDairy = Regex(
        """(?i)dairy milk|milk chocolate|chocolate|peanut butter|nut butter|almond butter|cashew butter|butterscotch|butter scotch|cookie|biscuit|cake|toffee|ice cream|custard|milk shake|milkshake"""
    )
    private fun isDairy(p: Product, tags: List<String>, hay: String): Boolean {
        if (plantMilkName.containsMatchIn(p.name) && !exactTag(tags, setOf("dairies", "dairy"))) return false
        if (exactTag(tags, dairyTags)) {
            // "milks" is a broad tag that also sits on plant milks; keep those on the drinks shelf.
            val onlyPlant = tags.any { it == "milks" || it == "milk" } &&
                tags.none { it in dairyTags && it != "milks" && it != "milk" } &&
                tags.any { t -> plantMilkWords.any { w -> w in t } }
            if (!onlyPlant) return true
        }
        if (tags.any { (it.endsWith("-milks") || it.endsWith("-milk")) && plantMilkWords.none { w -> w in it } }) return true
        return dairyName.containsMatchIn(hay) && !notDairy.containsMatchIn(p.name)
    }

    private fun isDrink(p: Product, tags: List<String>): Boolean {
        if (anyTag(tags, listOf("confectioner", "chocolate-egg", "easter", "chocolate-cand"))) return false
        if (anyTag(tags, listOf("biscuit", "cookie", "cake", "rusk", "cracker", "pasta", "noodle", "sauce", "chutney", "pickle"))) return false
        return Scoring.isDrink(p)
    }

    private val chipsTags = setOf(
        "salty-snacks", "salty-snacks-made-from-potato", "puffed-salty-snacks", "namkeen", "popcorn", "bhujia",
        "chips-and-fries", "corn-chips", "extruded-snacks", "potato-chips", "potato-crisps",
    )
    private val chipsName = Regex(
        """(?i)\b(chips|kurkure|namkeen|bhujia|bujia|mixture|sev|popcorn|makhana|bingo|pringles|puffcorn|bakarwadi|chivda|chevdo|chakli|mathri|papdi|gathiya|farsan|samosa|pakora|bhajiya|cutlet|peanuts?|almonds?|cashews?|pistachios?|walnuts?|raisins?|dates?|soya\s+sticks?|rice\s+cakes?)\b"""
    )
    private val notChips = Regex("""(?i)ice cream|biscuit|cookie|cake|chocolate|sweet""")
    private val sweetSmellingTags = listOf("sweet-snacks", "chocolate", "confectioner", "candy", "candies", "dessert")
    private fun isChips(p: Product, tags: List<String>, hay: String): Boolean {
        if (anyTag(tags, sweetSmellingTags)) return false
        return anyTag(tags, listOf("crisps", "chips")) || exactTag(tags, chipsTags) ||
            (chipsName.containsMatchIn(hay) && !notChips.containsMatchIn(p.name))
    }

    private val noodlesTags = listOf("noodle", "pasta", "vermicelli", "macaroni", "ramen")
    private val noodlesName = Regex("""(?i)\b(noodles?|pasta|maggi|yippee|vermicelli|macaroni|ramen|hakka)\b""")
    private val notNoodles = Regex("""(?i)noodle\s*(maker|bowl)|pasta\s*sauce|sauce|chutney""")
    private fun isNoodles(p: Product, tags: List<String>, hay: String) =
        (anyTag(tags, noodlesTags) && !anyTag(tags, listOf("sauce"))) ||
            (noodlesName.containsMatchIn(hay) && !notNoodles.containsMatchIn(p.name))

    private val breakfastTags = setOf(
        "breakfast-cereals", "muesli", "mueslis", "rolled-oats", "cereal-flakes", "cereals", "granola", "corn-flakes",
        "oat", "oats", "oatmeal", "porridge", "porridges", "flakes", "rolled-flakes", "cereal-bars", "oats-and-their-products",
    )
    private val breakfastName = Regex("""(?i)\b(oats|muesli|corn flakes|chocos|granola|cereal|dalia)\b""")
    private val notBreakfast = Regex("""(?i)biscuit|cookie|cake|chocolate""")
    private fun isBreakfast(p: Product, tags: List<String>, hay: String): Boolean {
        if (anyTag(tags, listOf("cereal-oils"))) return false
        // Tagged breakfast cereals stay breakfast even when chocolate is in the name (chocolate oats, Chocos).
        if (exactTag(tags, breakfastTags) || anyTag(tags, listOf("breakfast-cereal", "muesli", "granola", "corn-flakes", "rolled-oats", "rolled-flakes", "oats-and-their-products"))) return true
        if (notBreakfast.containsMatchIn(p.name)) return false
        return breakfastName.containsMatchIn(hay)
    }

    private val healthTags = listOf(
        "dietary-supplements", "bodybuilding-supplements", "protein-powders", "whey", "malt-flours",
        "instant-beverages", "health-drinks", "nutritional-supplements", "beverage-preparations", "beverage-mix",
        "drink-mixes", "coffee-mixes", "tea-mixes", "dehydrated-beverages", "dried-products-to-be-rehydrated",
        "dried-products", "coffees", "instant-coffees", "coffee", "teas",
    )
    private val healthName = Regex(
        """(?i)\b(horlicks|bournvita|boost|complan|protinex|ensure|protein\s+powder|whey|supplement|chyawanprash|malt\s+drink|malted\s+drink|malt-based)\b"""
    )
    private fun isHealth(tags: List<String>, hay: String) = anyTag(tags, healthTags) || healthName.containsMatchIn(hay)

    private val sweetTags = setOf(
        "chocolate", "chocolates", "confectioneries", "candies", "candy", "desserts", "sweets", "ice-creams",
        "ice-creams-and-sorbets", "mithai", "gulab-jamun", "chocolate-candies", "candy-chocolate-bars", "cakes",
        "pastries", "chocolate-soft-cake", "pies",
    )
    private val sweetName = Regex(
        """(?i)\b(chocolate|chocolates|candy|candies|toffee|mithai|laddoo|ladoo|barfi|halwa|rasgulla|gulab jamun|ice cream|kulfi|gems|kitkat|dairy milk|five star|munch|perk|soan papdi|cake|cakes|pastry|pastries|croissant|doughnut|donut|brownie|muffin|choco pie)\b"""
    )
    private val notSweet = Regex("""(?i)biscuit|cookie|sauce|syrup""")
    private val riceCakesName = Regex("""(?i)\brice\s+cakes?\b""")

    private fun isSweet(p: Product, tags: List<String>, hay: String): Boolean {
        if (riceCakesName.containsMatchIn(p.name)) return false
        return anyTag(tags, listOf("chocolate", "confectioner", "candies", "candy", "dessert", "sweet-spread", "mithai", "ice-cream", "cake", "pastr")) ||
            exactTag(tags, sweetTags) || (sweetName.containsMatchIn(hay) && !notSweet.containsMatchIn(p.name))
    }

    private val sauceTags = listOf(
        "sauce", "condiment", "spread", "jam", "pickle", "chutney", "mayonna", "ketchup", "vinegar", "dip",
        "nut-butter", "peanut-butter", "legume-butter", "oilseed-puree",
    )
    private val sauceName = Regex(
        """(?i)\b(sauce|ketchup|mayonnaise|mayo|jam|spread|chutney|pickle|achaar|achar|vinegar|dip|nutella|peanut butter|almond butter|cashew butter)\b"""
    )
    private val notSauce = Regex("""(?i)biscuit|cookie|cake|chips|namkeen""")
    private fun isSauce(p: Product, tags: List<String>, hay: String) =
        anyTag(tags, sauceTags) || (sauceName.containsMatchIn(hay) && !notSauce.containsMatchIn(p.name))

    private val stapleTags = listOf(
        "flour", "rice", "pulse", "legume", "grain", "semolina", "millet", "quinoa", "sattu",
        "poha", "dalia", "besan", "sooji", "suji", "dal",
    )
    private val stapleName = Regex(
        """(?i)\b(atta|maida|sooji|suji|besan|flour|rice|basmati|dal|pulse|chana|rajma|poha|dalia|semolina|wheat|gram|millet|jowar|bajra|ragi|quinoa|sattu|soya\s+chunks?|soya\s+wadi)\b"""
    )
    private val notStaple = Regex(
        """(?i)biscuit|cookie|cake|chips|namkeen|noodle|pasta|bread|rusk|papad|papdi|gathiya|farsan|samosa|pakora|bhajiya|cutlet|chocolate|bar\b|milk|drink|juice|sauce|oil"""
    )
    private fun isStaple(p: Product, tags: List<String>, hay: String) =
        (anyTag(tags, stapleTags) && !notStaple.containsMatchIn(p.name)) ||
            (stapleName.containsMatchIn(hay) && !notStaple.containsMatchIn(p.name))

    /** The shelf a product sits on, or null when it doesn't fit one of the shop's shelves. */
    fun shelf(product: Product): Shelf? {
        val tags = tagsOf(product)
        val hay = (product.name + " " + product.brand).lowercase()
        return when {
            isCooking(tags, hay) -> Shelf.COOKING
            isBiscuit(product, tags, hay) -> Shelf.BISCUITS
            isDairy(product, tags, hay) -> Shelf.DAIRY
            isDrink(product, tags) -> Shelf.DRINKS
            isChips(product, tags, hay) -> Shelf.CHIPS
            isNoodles(product, tags, hay) -> Shelf.NOODLES
            isHealth(tags, hay) -> Shelf.HEALTH_DRINKS
            isBreakfast(product, tags, hay) -> Shelf.BREAKFAST
            isSweet(product, tags, hay) -> Shelf.SWEETS
            isSauce(product, tags, hay) -> Shelf.SAUCES
            isStaple(product, tags, hay) -> Shelf.STAPLES
            else -> null
        }
    }

    private fun haystack(p: Product): List<String> = buildList {
        addAll(words(p.name))
        addAll(words(p.brand))
        addAll(words(p.barcode))
        for (tag in p.categories) addAll(words(tag.substringAfter(':')))
    }

    /**
     * Every word in the query must be the start of a word in the name, brand, barcode or categories.
     * So "parle g" finds Parle-G, "atta" finds atta packs, and "biscuit" finds the biscuit aisle.
     */
    fun matches(product: Product, query: String): Boolean {
        val tokens = words(query)
        if (tokens.isEmpty()) return false
        val hay = haystack(product)
        return tokens.all { q -> hay.any { it.startsWith(q) } }
    }

    /** Lower is a better match. Only meaningful when [matches] is true. */
    fun relevance(product: Product, query: String): Int {
        val tokens = words(query)
        val compact = query.trim().lowercase()
        val name = product.name.trim().lowercase()
        val brand = product.brand.trim().lowercase()
        val nameWords = words(product.name)
        val brandWords = words(product.brand)
        val queryWords = tokens.joinToString(" ")
        val first = tokens.firstOrNull() ?: return 5
        return when {
            product.barcode == compact || name == compact -> -2
            name.startsWith(compact) -> -1
            nameWords.joinToString(" ").startsWith(queryWords) -> 0
            brand.startsWith(compact) || brandWords.joinToString(" ").startsWith(queryWords) -> 1
            nameWords.any { it.startsWith(first) } -> 2
            tokens.all { q -> nameWords.any { it.startsWith(q) } } -> 3
            tokens.all { q -> (nameWords + brandWords).any { it.startsWith(q) } } -> 4
            else -> 5
        }
    }

    /** Lower sorts first on a shelf: good picks, then okay, limit, avoid, not enough data, cooking ingredients. */
    fun shelfRank(v: Verdict): Int = when (v) {
        Verdict.GOOD -> 0
        Verdict.OKAY -> 1
        Verdict.LIMIT -> 2
        Verdict.AVOID -> 3
        Verdict.UNKNOWN -> 4
        Verdict.NOT_RATED -> 5
    }

    /** A stable key for "the same pack listed twice": words of the name and brand, case and punctuation ignored. */
    fun packKey(p: Product): String = words(p.name).joinToString(" ") + "|" + words(p.brand).joinToString(" ")

    /** Drops repeat listings of the same pack (same name and brand), keeping the first in the given order. */
    fun dedupe(items: List<Alternative>): List<Alternative> = dedupeBy(items) { it.product }

    fun <T> dedupeBy(items: List<T>, product: (T) -> Product): List<T> {
        val seen = HashSet<String>()
        return items.filter { seen.add(packKey(product(it))) }
    }

    private val brandSentence = Regex("""(?i)\b(sold by|distributed by|manufactured by)\b""")

    /** A brand string that reads like a sentence or a number is a sign of a scraped entry. */
    internal fun brandLooksOdd(brand: String): Boolean {
        val b = brand.trim()
        return b.isNotEmpty() && (digitsOnly.matches(b) || b.length > 32 || brandSentence.containsMatchIn(b))
    }

    /**
     * One product per shelf per round, so a rail shows the worst (or best) of each aisle instead of ten biscuits.
     * Pass an already sorted list.
     */
    fun pick(items: List<Alternative>, limit: Int): List<Alternative> = spread(dedupe(items), limit)

    private fun spread(items: List<Alternative>, limit: Int): List<Alternative> {
        val order = Shelf.entries.map { it.label } + "other"
        val buckets = order.associateWith { ArrayDeque<Alternative>() }
        items.forEach { item ->
            val label = shelf(item.product)?.label ?: "other"
            buckets.getValue(label).addLast(item)
        }
        val out = mutableListOf<Alternative>()
        var added = true
        while (out.size < limit && added) {
            added = false
            for (label in order) {
                val queue = buckets.getValue(label)
                if (queue.isNotEmpty() && out.size < limit) {
                    out += queue.removeFirst()
                    added = true
                }
            }
        }
        return out
    }

    /** Products to flag on the homepage: best avoided, then limit-this packs with a high warning, spread across shelves. */
    fun harmful(items: List<Alternative>, limit: Int = 10): List<Alternative> {
        val ranked = items.filter {
            listed(it.product) && it.product.brand.isNotBlank() && !brandLooksOdd(it.product.brand) &&
                (it.assessment.verdict == Verdict.AVOID || (it.assessment.verdict == Verdict.LIMIT && it.assessment.highWarnings.isNotEmpty()))
        }.sortedWith(
            compareBy<Alternative> { if (it.assessment.verdict == Verdict.AVOID) 0 else 1 }
                .thenBy { it.assessment.score ?: Int.MAX_VALUE }
                .thenBy { if (it.product.imageUrl == null) 1 else 0 }
                .thenBy { if (it.product.brand.isBlank()) 1 else 0 }
                .thenBy { if (brandLooksOdd(it.product.brand)) 1 else 0 }
                .thenBy { it.product.name.lowercase() }
        )
        return spread(dedupe(ranked), limit)
    }

    /** Only fully-checked, good-verdict products on a shelf; never "not enough data" or cooking ingredients. */
    fun goodPicks(items: List<Alternative>, limit: Int = 10): List<Alternative> {
        val ranked = items.filter {
            listed(it.product) && shelf(it.product) != null && it.product.brand.isNotBlank() && !brandLooksOdd(it.product.brand) &&
                it.assessment.verdict == Verdict.GOOD && it.assessment.missing.isEmpty() && Scoring.hasIngredients(it.product)
        }.sortedWith(
            compareByDescending<Alternative> { it.assessment.score ?: -1 }
                .thenBy { if (it.product.brand.isBlank()) 1 else 0 }
                .thenBy { if (it.product.imageUrl == null) 1 else 0 }
                .thenBy { it.product.name.lowercase() }
        )
        return spread(dedupe(ranked), limit)
    }
}
