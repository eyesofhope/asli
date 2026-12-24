package `in`.asli.core

/**
 * A curated list of additives commonly printed on Indian packs, by INS number.
 * Ratings are deliberately conservative: "Avoid" is reserved for substances a regulator
 * has banned or withdrawn somewhere. Every non-low rating says who says so.
 */
object Additives {
    private const val EU_COLOUR = "EU Regulation 1333/2008, Annex V warning"
    private const val COLOUR_NOTE = "The EU requires a warning that it may affect activity and attention in children."

    private fun a(code: String, name: String, role: String, risk: Risk, note: String, source: String = "") =
        code to Additive(code, name, role, risk, note, source)

    private val table: Map<String, Additive> = mapOf(
        a("100", "Curcumin", "Colour", Risk.LOW, "Colour from turmeric."),
        a("101", "Riboflavin", "Colour", Risk.LOW, "Vitamin B2."),
        a("102", "Tartrazine", "Colour", Risk.MODERATE, COLOUR_NOTE, EU_COLOUR),
        a("104", "Quinoline yellow", "Colour", Risk.MODERATE, COLOUR_NOTE, EU_COLOUR),
        a("110", "Sunset yellow FCF", "Colour", Risk.MODERATE, COLOUR_NOTE, EU_COLOUR),
        a("122", "Carmoisine", "Colour", Risk.MODERATE, COLOUR_NOTE, EU_COLOUR),
        a("124", "Ponceau 4R", "Colour", Risk.MODERATE, COLOUR_NOTE, EU_COLOUR),
        a("127", "Erythrosine", "Colour", Risk.HIGH, "The US withdrew its authorisation for use in food in 2025.", "US FDA, January 2025"),
        a("129", "Allura red AC", "Colour", Risk.MODERATE, COLOUR_NOTE, EU_COLOUR),
        a("132", "Indigotine", "Colour", Risk.LIMITED, "Synthetic colour that adds no food value.", "EFSA re-evaluation"),
        a("133", "Brilliant blue FCF", "Colour", Risk.LIMITED, "Synthetic colour that adds no food value.", "EFSA re-evaluation"),
        a("150a", "Plain caramel", "Colour", Risk.LOW, "Heated sugar used as colour."),
        a("150c", "Ammonia caramel", "Colour", Risk.MODERATE, "Can contain 4-MEI, classed as possibly carcinogenic.", "IARC Group 2B (4-MEI)"),
        a("150d", "Sulphite ammonia caramel", "Colour", Risk.MODERATE, "Can contain 4-MEI, classed as possibly carcinogenic.", "IARC Group 2B (4-MEI)"),
        a("160a", "Carotenes", "Colour", Risk.LOW, "Plant pigment."),
        a("160c", "Paprika extract", "Colour", Risk.LOW, "Colour from paprika."),
        a("171", "Titanium dioxide", "Colour", Risk.HIGH, "Banned as a food additive in the EU since 2022.", "EFSA 2021; EU 2022/63"),
        a("200", "Sorbic acid", "Preservative", Risk.LOW, "Common mould inhibitor."),
        a("202", "Potassium sorbate", "Preservative", Risk.LOW, "Common mould inhibitor."),
        a("211", "Sodium benzoate", "Preservative", Risk.MODERATE, "Can form small amounts of benzene alongside vitamin C.", "US FDA"),
        a("220", "Sulphur dioxide", "Preservative", Risk.LIMITED, "Can trigger reactions in sulphite-sensitive people and asthmatics.", "JECFA"),
        a("223", "Sodium metabisulphite", "Preservative", Risk.LIMITED, "Can trigger reactions in sulphite-sensitive people and asthmatics.", "JECFA"),
        a("224", "Potassium metabisulphite", "Preservative", Risk.LIMITED, "Can trigger reactions in sulphite-sensitive people and asthmatics.", "JECFA"),
        a("249", "Potassium nitrite", "Preservative", Risk.MODERATE, "Used in processed meat, which is linked to bowel cancer.", "IARC"),
        a("250", "Sodium nitrite", "Preservative", Risk.MODERATE, "Used in processed meat, which is linked to bowel cancer.", "IARC"),
        a("260", "Acetic acid", "Acidity regulator", Risk.LOW, "The acid in vinegar."),
        a("270", "Lactic acid", "Acidity regulator", Risk.LOW, "Found in curd."),
        a("282", "Calcium propionate", "Preservative", Risk.LOW, "Common bread preservative."),
        a("296", "Malic acid", "Acidity regulator", Risk.LOW, "Found in fruit."),
        a("300", "Ascorbic acid", "Antioxidant", Risk.LOW, "Vitamin C."),
        a("319", "TBHQ", "Antioxidant", Risk.LIMITED, "Synthetic antioxidant for oils with a low daily limit.", "JECFA"),
        a("320", "BHA", "Antioxidant", Risk.MODERATE, "Classed as possibly carcinogenic.", "IARC Group 2B"),
        a("321", "BHT", "Antioxidant", Risk.LIMITED, "Synthetic antioxidant with a low daily limit.", "EFSA 2012"),
        a("322", "Lecithin", "Emulsifier", Risk.LOW, "Usually from soy or sunflower."),
        a("330", "Citric acid", "Acidity regulator", Risk.LOW, "Found in citrus fruit."),
        a("331", "Sodium citrates", "Acidity regulator", Risk.LOW, "Salts of citric acid."),
        a("338", "Phosphoric acid", "Acidity regulator", Risk.LIMITED, "Heavy cola intake is associated with lower bone density.", "Observational studies"),
        a("339", "Sodium phosphates", "Acidity regulator", Risk.LIMITED, "Adds to phosphate intake, a concern with kidney disease.", "EFSA 2019"),
        a("341", "Calcium phosphates", "Raising agent", Risk.LOW, "Mineral salt."),
        a("407", "Carrageenan", "Thickener", Risk.LIMITED, "Gut effects are still debated.", "JECFA; ongoing research"),
        a("412", "Guar gum", "Thickener", Risk.LOW, "Fibre from guar beans."),
        a("415", "Xanthan gum", "Thickener", Risk.LOW, "Made by fermentation."),
        a("422", "Glycerol", "Humectant", Risk.LOW, "Keeps food moist."),
        a("433", "Polysorbate 80", "Emulsifier", Risk.LIMITED, "Animal studies suggest it can disturb gut lining.", "Early research"),
        a("440", "Pectin", "Thickener", Risk.LOW, "Fibre from fruit."),
        a("450", "Diphosphates", "Raising agent", Risk.LIMITED, "Adds to phosphate intake, a concern with kidney disease.", "EFSA 2019"),
        a("451", "Triphosphates", "Humectant", Risk.LIMITED, "Adds to phosphate intake, a concern with kidney disease.", "EFSA 2019"),
        a("452", "Polyphosphates", "Stabiliser", Risk.LIMITED, "Adds to phosphate intake, a concern with kidney disease.", "EFSA 2019"),
        a("466", "Carboxymethyl cellulose", "Thickener", Risk.LIMITED, "Early research suggests it can disturb gut bacteria.", "Early research"),
        a("471", "Mono- and diglycerides", "Emulsifier", Risk.LIMITED, "Fat-based emulsifier typical of ultra-processed food.", "Observational studies"),
        a("472e", "DATEM", "Emulsifier", Risk.LIMITED, "Emulsifier typical of ultra-processed food.", "Observational studies"),
        a("476", "Polyglycerol polyricinoleate", "Emulsifier", Risk.LOW, "Common in chocolate."),
        a("500", "Sodium carbonates", "Raising agent", Risk.LOW, "Includes baking soda."),
        a("501", "Potassium carbonates", "Acidity regulator", Risk.LOW, "Mineral salt."),
        a("503", "Ammonium carbonates", "Raising agent", Risk.LOW, "Leavening salt."),
        a("508", "Potassium chloride", "Thickener", Risk.LOW, "Mineral salt."),
        a("551", "Silicon dioxide", "Anti-caking agent", Risk.LOW, "Stops powders clumping."),
        a("621", "Monosodium glutamate", "Flavour enhancer", Risk.LIMITED, "Considered safe by regulators; some people report sensitivity. Often signals a heavily flavoured snack.", "JECFA; FSSAI"),
        a("627", "Disodium guanylate", "Flavour enhancer", Risk.LIMITED, "A purine source; relevant if you have gout.", "JECFA"),
        a("631", "Disodium inosinate", "Flavour enhancer", Risk.LIMITED, "A purine source; may be animal-derived.", "JECFA"),
        a("635", "Disodium ribonucleotides", "Flavour enhancer", Risk.LIMITED, "A purine source; relevant if you have gout.", "JECFA"),
        a("924", "Potassium bromate", "Flour treatment", Risk.HIGH, "Banned in India since 2016.", "FSSAI; IARC Group 2B"),
        a("950", "Acesulfame potassium", "Sweetener", Risk.MODERATE, "WHO advises against relying on non-sugar sweeteners for weight control.", "WHO guideline 2023"),
        a("951", "Aspartame", "Sweetener", Risk.MODERATE, "Classed as possibly carcinogenic; the daily limit was left unchanged.", "IARC Group 2B, 2023"),
        a("954", "Saccharin", "Sweetener", Risk.MODERATE, "WHO advises against relying on non-sugar sweeteners for weight control.", "WHO guideline 2023"),
        a("955", "Sucralose", "Sweetener", Risk.MODERATE, "WHO advises against relying on non-sugar sweeteners for weight control.", "WHO guideline 2023"),
        a("960", "Steviol glycosides", "Sweetener", Risk.LIMITED, "Plant-derived sweetener, still covered by WHO sweetener advice.", "WHO guideline 2023"),
        a("965", "Maltitol", "Sweetener", Risk.LIMITED, "Can cause bloating; still raises blood sugar.", "EU labelling rules"),
    )

    /** "en:e500ii", "INS 150 d" and "E621" all resolve to a table key. */
    private val separators = Regex("""[\s\-]""")
    private val codeRule = Regex("""^(\d{3,4})([a-h])?""")

    fun canonical(code: String): String {
        val c = code.lowercase().substringAfter(':').removePrefix("ins").removePrefix("e").replace(separators, "")
        val m = codeRule.find(c) ?: return c
        val (number, letter) = m.destructured
        return if (letter.isNotEmpty() && table.containsKey(number + letter)) number + letter else number
    }

    fun lookup(code: String): Additive {
        val key = canonical(code)
        return table[key] ?: Additive(key, "INS $key", "Additive", Risk.UNKNOWN, "We haven't reviewed this one yet, so it doesn't affect the score.")
    }

    private val classWords = Regex(
        """(?i)(preservatives?|colou?rs?|acidity regulators?|emulsifiers?|emulsifying(?: agents?)?|thickeners?|stabili[sz]ers?|raising agents?|leavening agents?|humectants?|antioxidants?|flavou?r enhancers?|sweeteners?|anti-?caking agents?|flour treatment agents?|improvers?|sequestrants?|firming agents?|gelling agents?|dough conditioners?)\s*(?:\[[^\]]*])?\s*[\(\[\{:]"""
    )
    private val prefixed = Regex("""(?i)\b(?:INS|E)\s*[-.]?\s*(\d{3,4}\s?[a-h]?)(?![\d%])""")
    private val number = Regex("""(?<![\d.])(\d{3,4}[a-h]?)(?![\d.]|\s*%|\s*(?:g|mg|ml|kcal)\b)""")

    /** Finds INS codes in a printed ingredient list, e.g. "Thickeners (508 & 412)". */
    fun extractCodes(ingredients: String): List<String> {
        val found = LinkedHashSet<String>()
        prefixed.findAll(ingredients).forEach { found += canonical(it.groupValues[1]) }
        classWords.findAll(ingredients).forEach { match ->
            val start = match.range.last + 1
            var depth = 1
            var end = start
            val colon = match.value.endsWith(":")
            while (end < ingredients.length) {
                val ch = ingredients[end]
                if (ch == '(' || ch == '[' || ch == '{') depth++
                if (ch == ')' || ch == ']' || ch == '}') depth--
                if (depth == 0 || (colon && (ch == '.' || ch == ';'))) break
                end++
            }
            number.findAll(ingredients.substring(start, end)).forEach { found += canonical(it.value) }
        }
        return found.toList()
    }
}
