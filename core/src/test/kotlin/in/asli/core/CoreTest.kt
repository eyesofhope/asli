package `in`.asli.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodeTest {
    @Test fun validatesIndianEan13() {
        assertTrue(Barcode.isValidGtin("8901058000290"))
        assertTrue(!Barcode.isValidGtin("8901058000291"))
    }

    @Test fun readsPlainBarcodeUpcAndDigitalLink() {
        assertEquals(ScanResult.ProductCode("8901058000290"), Barcode.parse("8901058000290"))
        assertEquals(ScanResult.ProductCode("0036000291452"), Barcode.parse("036000291452"))
        assertEquals(ScanResult.ProductCode("8901058000290"), Barcode.parse("https://id.gs1.org/01/08901058000290/10/AB1"))
        assertEquals(ScanResult.ProductCode("8901058000290"), Barcode.parse("(01)08901058000290(17)270101"))
    }

    @Test fun marketingQrIsALinkNotAProduct() {
        assertTrue(Barcode.parse("https://brand.example/offer") is ScanResult.Link)
        assertTrue(Barcode.parse("upi://pay?pa=a@b") is ScanResult.Unsupported)
    }
}

class AdditivesTest {
    @Test fun extractsBracketedInsNumbersFromRealMaggiText() {
        val text = "Refined wheat flour (Maida), Palm oil, Thickeners (508 & 412). Acidity regulators (501(i) & 500(i)) and Humectant (451(i)). Colour (150d), Flavour enhancer (635). Mixed spices (25.6%)"
        assertEquals(listOf("508", "412", "501", "500", "451", "150d", "635"), Additives.extractCodes(text))
    }

    @Test fun ignoresPercentagesAndWeights() {
        assertEquals(emptyList<String>(), Additives.extractCodes("Wheat (100%), Sugar 250 g, Emulsifier (from soy 100%)"))
    }

    @Test fun normalisesTags() {
        assertEquals("150d", Additives.canonical("en:e150d"))
        assertEquals("500", Additives.canonical("en:e500ii"))
        assertEquals("621", Additives.canonical("INS 621"))
    }
}

private fun product(
    name: String = "Test", ingredients: String = "", n: Nutrients = Nutrients(), categories: List<String> = emptyList(),
    codes: List<String> = emptyList(), nova: Int? = null,
) = Product("8901058000290", name, ingredientsText = ingredients, nutrients = n, categories = categories, additiveCodes = codes, novaGroup = nova)

class ScoringTest {
    private val healthy = Nutrients(energyKcal = 370.0, sugarG = 1.0, satFatG = 1.4, sodiumMg = 5.0, fibreG = 10.0, proteinG = 13.0, totalFatG = 7.0, carbsG = 66.0)

    @Test fun plainOatsAreGood() {
        val a = Scoring.assess(product("Rolled Oats", "Rolled oats", healthy, nova = 1))
        assertEquals(Verdict.GOOD, a.verdict)
    }

    @Test fun sugaryFattyBiscuitIsCappedAndLowRated() {
        val a = Scoring.assess(product("Cream biscuit", "Maida, sugar, palm oil", Nutrients(energyKcal = 500.0, sugarG = 38.0, satFatG = 11.0, sodiumMg = 300.0), nova = 4))
        assertEquals(listOf(Nutrient.SUGAR, Nutrient.SAT_FAT), a.highWarnings)
        assertTrue(a.score!! <= 34)
        assertTrue(a.verdict == Verdict.LIMIT || a.verdict == Verdict.AVOID)
    }

    @Test fun colaUsesDrinkThresholds() {
        val a = Scoring.assess(product("Cola", "Carbonated water, sugar", Nutrients(sugarG = 10.9, satFatG = 0.0, sodiumMg = 10.0), listOf("en:beverages", "en:sodas"), nova = 4))
        assertTrue(a.isDrink)
        assertEquals(listOf(Nutrient.SUGAR), a.highWarnings)
        assertTrue(a.score!! <= 49)
    }

    @Test fun noodlesInPlantBasedFoodsAndBeveragesCategoryAreNotADrink() {
        assertTrue(!Scoring.isDrink(product(categories = listOf("en:plant-based-foods-and-beverages", "en:instant-noodles"))))
    }

    @Test fun colasAndFlavouredMilksUseDrinkThresholds() {
        assertTrue(Scoring.isDrink(product("Coca-Cola Original", categories = listOf("en:beverages", "en:carbonated-drinks", "en:colas"))))
        assertTrue(Scoring.isDrink(product("Mango Drink", categories = listOf("en:beverages", "en:fruit-juices"))))
        assertTrue(Scoring.isDrink(product("Amul Kool", categories = listOf("en:dairies", "en:flavoured-milks"))))
    }

    @Test fun drinkPowdersAndTeaBagsAreNotDrinks() {
        assertTrue(!Scoring.isDrink(product("Tang Orange", categories = listOf("en:beverages", "en:beverage-powders"))))
        assertTrue(!Scoring.isDrink(product("Tetley Green Tea", categories = listOf("en:beverages", "en:tea-bags"))))
        assertTrue(!Scoring.isDrink(product("Nescafe Classic", categories = listOf("en:beverages", "en:instant-coffee"))))
        assertTrue(!Scoring.isDrink(product("Rose Sharbat", categories = listOf("en:beverages", "en:syrups"))))
        assertTrue(!Scoring.isDrink(product("Horlicks Chocolate Delight", categories = listOf("en:beverages", "en:beverage-preparations", "en:instant-beverages", "en:sweetened-beverages"))))
        assertTrue(!Scoring.isDrink(product("Rose Sharbat", categories = listOf("en:beverages", "en:syrups"))))
        assertTrue(Scoring.isDrink(product("Milk", categories = listOf("en:dairies", "en:milks-liquid-and-powder", "en:milks", "en:whole-milks"))))
        // Stray Open Food Facts tags must not hide an obvious soft drink or plant milk.
        assertTrue(Scoring.isDrink(product("Sprite", categories = listOf("en:beverages-and-beverages-preparations", "en:beverages", "en:sodas", "en:sweetened-beverages"))))
        assertTrue(Scoring.isDrink(product("Cola", categories = listOf("en:amber-maple-syrups", "en:Cold drinks", "en:Natural juice"))))
        assertTrue(Scoring.isDrink(product("Almond milk", categories = listOf("en:plant-based-foods-and-beverages", "en:plant-based-milks"))))
        assertTrue(!Scoring.isDrink(product("Instant noodles", categories = listOf("en:plant-based-foods-and-beverages", "en:instant-noodles"))))
        assertTrue(!Scoring.isDrink(product("Cola syrup", categories = listOf("en:syrups", "en:colas"))))
        // Ready juices and sparkling drinks often carry the generic beverages parent tag.
        assertTrue(Scoring.isDrink(product("Frooti mango drink", categories = listOf("en:beverages-and-beverages-preparations", "en:plant-based-foods-and-beverages", "en:beverages", "en:fruit-based-foods-and-beverages", "en:fruit-based-beverages", "en:sweetened-beverages"))))
        assertTrue(Scoring.isDrink(product("Appy Fizz Apple Flavoured Sparkling Drink", categories = listOf("en:beverages-and-beverages-preparations", "en:beverages"))))
        assertTrue(Scoring.isDrink(product("Swing Coconut Water", categories = listOf("en:beverages-and-beverages-preparations", "en:beverages"))))
        assertTrue(!Scoring.isDrink(product("Black Raisins", categories = listOf("en:plant-based-foods", "en:fruit-based-foods-and-beverages", "en:dried-fruits", "en:raisins"))))
        assertTrue(!Scoring.isDrink(product("Kinder joy boy", categories = listOf("en:confectioneries", "en:chocolate-candies", "en:chocolate-eggs", "en:easter-foods-and-drinks"))))
    }

    @Test fun nameFallbackCatchesDrinksWithoutCategories() {
        assertTrue(Scoring.isDrink(product("Coca-Cola Original")))
        assertTrue(Scoring.isDrink(product("Tender Coconut Water")))
        assertTrue(Scoring.isDrink(product("Milk", categories = emptyList())))
        assertTrue(!Scoring.isDrink(product("Orange Juice Powder")))
        assertTrue(!Scoring.isDrink(product("Chocolate Cake")))
        assertTrue(!Scoring.isDrink(product("Cola Gummies", categories = listOf("en:snacks", "en:candies"))))
    }

    @Test fun sugaryColaIsCappedLikeAnyOtherDrink() {
        val a = Scoring.assess(product("Cola", "Carbonated water, sugar", Nutrients(energyKcal = 44.0, sugarG = 10.9, satFatG = 0.0, sodiumMg = 10.0), listOf("en:beverages", "en:carbonated-drinks", "en:colas"), nova = 4))
        assertEquals(Verdict.LIMIT, a.verdict)
        assertTrue(a.score!! <= 49)
    }

    @Test fun missingNumbersNeverProduceAGoodVerdict() {
        val a = Scoring.assess(product(n = Nutrients(sugarG = 1.0)))
        assertEquals(Verdict.UNKNOWN, a.verdict)
        assertNull(a.score)
    }

    @Test fun missingNumbersStillAllowABadVerdict() {
        val a = Scoring.assess(product(n = Nutrients(sugarG = 50.0)))
        assertNotNull(a.score)
        assertTrue(a.score!! <= 49)
    }

    @Test fun impossibleDatabaseValuesAreIgnoredAndReported() {
        val a = Scoring.assess(product(n = Nutrients(sugarG = 32.9, satFatG = 9.5, sodiumMg = 211_000.0)))
        assertTrue(a.readings.none { it.nutrient == Nutrient.SODIUM })
        assertTrue(a.dataWarnings.any { "sodium" in it })
    }

    @Test fun zeroSodiumWithSaltListedCountsAsMissing() {
        val a = Scoring.assess(product(ingredients = "Potato, oil, salt", n = Nutrients(sugarG = 1.0, satFatG = 1.0, sodiumMg = 0.0)))
        assertEquals(Verdict.UNKNOWN, a.verdict)
    }

    @Test fun saltIsNotScored() {
        val a = Scoring.assess(product("Tata Salt", "Salt", Nutrients(sugarG = 0.0, satFatG = 0.0, sodiumMg = 38700.0)))
        assertEquals(Verdict.NOT_RATED, a.verdict)
    }

    @Test fun breakdownAddsUpToScoreWhenNotCapped() {
        val a = Scoring.assess(product(ingredients = "Oats, sugar, palm oil, salt", n = Nutrients(sugarG = 10.0, satFatG = 2.0, sodiumMg = 200.0)))
        assertNull(a.capReason)
        assertEquals(a.score, 100 + a.breakdown.sumOf { it.points })
    }

    @Test fun missingIngredientsNeverProduceAGoodVerdict() {
        val a = Scoring.assess(product("Mystery oats", ingredients = "", n = Nutrients(sugarG = 1.0, satFatG = 1.0, sodiumMg = 10.0, fibreG = 8.0, proteinG = 10.0)))
        assertEquals(Verdict.UNKNOWN, a.verdict)
        assertNull(a.score)
        assertTrue("ingredients" in a.missing)
    }

    @Test fun goodVerdictNeedsBothNumbersAndIngredients() {
        val a = Scoring.assess(product("Rolled Oats", ingredients = "Rolled oats", n = Nutrients(sugarG = 1.0, satFatG = 1.0, sodiumMg = 5.0, fibreG = 10.0, proteinG = 12.0)))
        assertEquals(Verdict.GOOD, a.verdict)
        assertTrue(a.missing.isEmpty())
    }

    @Test fun bannedAdditiveCapsScore() {
        val a = Scoring.assess(product(ingredients = "Water, Colour (127)", n = Nutrients(sugarG = 0.0, satFatG = 0.0, sodiumMg = 0.0)))
        assertEquals(49, a.score)
    }
}

class ClaimsTest {
    @Test fun attaClaimWithMaidaFirst() {
        val c = Claims.check(product("Atta Biscuits", "Refined wheat flour (Maida) (45%), Sugar, Palm oil, Whole wheat flour (Atta) (15%)"))
        assertTrue(c.any { "maida" in it.finding })
        assertTrue(c.any { "palm oil" in it.finding })
    }

    @Test fun honestAttaIsNotFlagged() {
        assertTrue(Claims.check(product("Whole Wheat Atta", "Whole wheat")).isEmpty())
    }

    @Test fun lowHeroPercentage() {
        val c = Claims.check(product("Mango Drink", "Water, Mango pulp (11%), Sugar"))
        assertTrue(c.any { "11%" in it.finding })
    }

    @Test fun hiddenSugarsAreCountedOnce() {
        assertEquals(listOf("Sugar", "Invert syrup", "Liquid glucose", "Maltodextrin"),
            Ingredients.sugarAliases("Sugar, Invert sugar syrup, Liquid glucose, Maltodextrin"))
        assertEquals(emptyList<String>(), Ingredients.sugarAliases("Water, no added sugar, sugar-free mix"))
    }
}

class OffJsonTest {
    @Test fun parsesStringNumbersAndConvertsSodiumToMilligrams() {
        val json = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"code":"8901058000290","product_name":"Maggi","nutriments":{"sugars_100g":"1.8","sodium_100g":1.0},"additives_tags":["en:e150d"]}"""
        ) as kotlinx.serialization.json.JsonObject
        val p = OffJson.parse(json)!!
        assertEquals(1.8, p.nutrients.sugarG!!, 0.001)
        assertEquals(1000.0, p.nutrients.sodiumMg!!, 0.001)
        assertNull(p.nutrients.satFatG)
        assertEquals(p, OffJson.parse(OffJson.write(p)))
    }

    @Test fun expandsUpcE() {
        assertEquals("042100005264", Barcode.expandUpcE("04252614"))
    }
}

class ProfileTest {
    @Test fun alertsFollowTheProfile() {
        val p = product("Masala snack", "Potato, Onion powder, Milk solids, Salt", Nutrients(sugarG = 2.0, satFatG = 12.0, sodiumMg = 900.0))
        val alerts = Profile.alerts(p, Scoring.assess(p), setOf(Concern.BLOOD_PRESSURE, Concern.MILK, Concern.JAIN, Concern.GLUTEN))
        assertEquals(setOf(Concern.BLOOD_PRESSURE, Concern.MILK, Concern.JAIN), alerts.map { it.concern }.toSet())
    }
}

class LabelParserTest {
    private fun line(text: String, left: Int, top: Int) = OcrLine(text, left, top, top + 20)

    @Test fun readsATwoColumnTableByRow() {
        val lines = listOf(
            line("Nutrition Information", 0, 0), line("Per 100 g", 300, 0),
            line("Energy (kcal)", 0, 30), line("489", 300, 32),
            line("Total Sugars (g)", 0, 60), line("25.5", 300, 61), line("5%", 420, 61),
            line("Added Sugars (g)", 0, 90), line("24.0", 300, 90),
            line("Saturated Fat", 0, 120), line("6.0 g", 300, 121),
            line("Sodium", 0, 150), line("281 mg", 300, 149),
        )
        val n = LabelParser.nutrients(LabelParser.rows(lines))
        assertEquals(489.0, n.energyKcal!!, 0.01)
        assertEquals(25.5, n.sugarG!!, 0.01)
        assertEquals(6.0, n.satFatG!!, 0.01)
        assertEquals(281.0, n.sodiumMg!!, 0.01)
    }

    @Test fun extractsIngredientsUpToTheNextSection() {
        val text = "INGREDIENTS: Wheat flour, Sugar,\nPalm oil, Salt.\nNUTRITION INFORMATION\nEnergy 450"
        assertEquals("Wheat flour, Sugar, Palm oil, Salt", LabelParser.ingredients(text))
    }

    @Test fun stopsIngredientsAtAllergenOrFssaiLines() {
        assertEquals(
            "Wheat flour, sugar, palm oil",
            LabelParser.ingredients("Ingredients: Wheat flour, sugar, palm oil. Contains wheat, milk. FSSAI Lic No. 123"),
        )
        assertEquals(
            "Rice, water, salt",
            LabelParser.ingredients("INGREDIENTS - Rice, water, salt\nAllergen: sesame"),
        )
        assertEquals(
            "Rice, water",
            LabelParser.ingredients("Ingredients:\nRice, water.\nFSSAI Lic. No. 10012345678901"),
        )
    }

    @Test fun convertsEnergyFromKilojoules() {
        val n = LabelParser.nutrients(listOf("Energy 2000 kJ"))
        assertEquals(2000.0 / 4.184, n.energyKcal!!, 0.01)
        assertEquals(478.0, n.energyKcal!!, 0.05)
    }

    @Test fun convertsSaltMilligramsAndGramsToSodium() {
        assertEquals(314.72, LabelParser.nutrients(listOf("Salt 800 mg")).sodiumMg!!, 0.01)
        assertEquals(786.8, LabelParser.nutrients(listOf("Salt 2 g")).sodiumMg!!, 0.01)
        assertEquals(1200.0, LabelParser.nutrients(listOf("Sodium 1.2 g")).sodiumMg!!, 0.01)
        assertEquals(320.0, LabelParser.nutrients(listOf("Sodium (mg) 320")).sodiumMg!!, 0.01)
    }

    @Test fun readsFattyAcidCarbsProteinAndFibreRows() {
        val n = LabelParser.nutrients(
            listOf(
                "Saturated Fatty Acids (g) 5.2",
                "Trans Fatty Acids 0.2 g",
                "Carbohydrates 62.4 g",
                "Protein 7.2 g",
                "Dietary Fibre 3 g",
            ),
        )
        assertEquals(5.2, n.satFatG!!, 0.01)
        assertEquals(0.2, n.transFatG!!, 0.01)
        assertEquals(62.4, n.carbsG!!, 0.01)
        assertEquals(7.2, n.proteinG!!, 0.01)
        assertEquals(3.0, n.fibreG!!, 0.01)
    }

    @Test fun ignoresAdditiveNamesContainingSodium() {
        val n = LabelParser.nutrients(
            listOf(
                "Sodium benzoate (INS 211) 0.1 g",
                "Sodium 410 mg",
                "Ingredients: Wheat flour, salt, sodium bicarbonate",
            ),
        )
        assertEquals(410.0, n.sodiumMg!!, 0.01)
        assertNull(n.sugarG)
    }
}
