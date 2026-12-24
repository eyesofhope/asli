package `in`.asli.core

import java.io.File
import java.util.zip.GZIPInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopTest {
    private fun product(
        name: String,
        brand: String = "",
        code: String = "8901719134845",
        categories: List<String> = emptyList(),
        ingredients: String = "Wheat flour, sugar",
    ) = Product(barcode = code, name = name, brand = brand, categories = categories, ingredientsText = ingredients)

    @Test fun shelvesMatchEverydayIndianPacks() {
        assertEquals(Shelf.BISCUITS, Shop.shelf(product("Parle-G Biscuit", "Parle", categories = listOf("en:biscuits", "en:dry-biscuits"))))
        assertEquals(Shelf.DRINKS, Shop.shelf(product("Coca-Cola Original", "Coca-Cola", categories = listOf("en:colas", "en:caffeinated-colas"))))
        assertEquals(Shelf.NOODLES, Shop.shelf(product("Maggi 2-minute noodles Masala", "maggi", categories = listOf("en:instant-noodles", "en:noodles"))))
        assertEquals(Shelf.DAIRY, Shop.shelf(product("Amul Pasteurized Butter", "Amul", categories = listOf("en:milkfat", "en:butters"))))
        assertEquals(Shelf.BREAKFAST, Shop.shelf(product("Quaker Oats", "Pepsico", categories = listOf("en:breakfast-cereals", "en:oats"))))
        assertEquals(Shelf.CHIPS, Shop.shelf(product("Lay's Potato Chips", "lay-s", categories = listOf("en:potato-crisps"))))
        assertEquals(Shelf.SWEETS, Shop.shelf(product("Cadbury Dairy Milk", "Cadbury", categories = listOf("en:chocolates", "en:chocolate-candies"))))
        assertEquals(Shelf.SAUCES, Shop.shelf(product("Fresh Tomato Ketchup", "Kissan", categories = listOf("en:tomato-ketchup", "en:ketchups"))))
        assertEquals(Shelf.STAPLES, Shop.shelf(product("Aashirvaad Superior MP Atta", "aashirvaad", categories = listOf("en:wheat-flours"))))
        assertEquals(Shelf.COOKING, Shop.shelf(product("Tata Salt", "Tata", categories = listOf("en:table-salts"))))
        assertEquals(Shelf.HEALTH_DRINKS, Shop.shelf(product("Bournvita", "Cadbury", categories = listOf("en:beverage-preparations"))))
        assertEquals(Shelf.SWEETS, Shop.shelf(product("Brittania Gobbles Chocolate Cake", "Brittania", categories = listOf("en:desserts", "en:cakes", "en:biscuits-and-cakes"))))
        assertEquals(Shelf.SWEETS, Shop.shelf(product("Dairy Milk Silk Roast Almond", "Cadbury", categories = listOf("en:sweet-snacks", "en:chocolates", "en:chocolates-with-almonds"))))
        assertEquals(Shelf.BISCUITS, Shop.shelf(product("Creamy Water Biscuits", "Pickwick", categories = listOf("en:biscuits", "en:confectioneries"))))
        assertEquals(Shelf.BREAKFAST, Shop.shelf(product("Alpino Super Oats Chocolate", "Alpino", categories = listOf("en:breakfast-cereals", "en:oats-and-their-products"))))
        assertEquals(Shelf.HEALTH_DRINKS, Shop.shelf(product("Tang Instant Drink Mix", "tang", categories = listOf("en:beverages-and-beverages-preparations", "en:beverage-preparations"))))
        assertEquals(Shelf.HEALTH_DRINKS, Shop.shelf(product("Maxim Mocha gold", "Dongsuh Foods Corp", categories = listOf("en:beverages", "en:dehydrated-beverages", "en:dried-products-to-be-rehydrated", "en:coffees"))))
        assertEquals(Shelf.CHIPS, Shop.shelf(product("Haldiram's Soya Sticks", "Haldiram's", categories = listOf("en:snacks"))))
        assertEquals(Shelf.DRINKS, Shop.shelf(product("Appy Fizz Apple Flavoured Sparkling Drink", "Parle Agro", categories = listOf("en:beverages-and-beverages-preparations", "en:beverages"))))
    }

    @Test fun listedHidesJunkAndNonFood() {
        assertTrue(Shop.listed(product("Parle-G Biscuit", "Parle")))
        assertFalse(Shop.listed(product("Test Apple", "Harvest Box")))
        assertFalse(Shop.listed(product("8901063019201", "britannia")))
        assertFalse(Shop.listed(product("SHARE BAG You buy, we donate", "")))
        assertFalse(Shop.listed(product("ACTIVE SALT", "Colgate", categories = listOf("en:toothpastes", "en:non-food-products"))))
        assertFalse(Shop.listed(product("Visible White Purple", "Colgate")))
        assertFalse(Shop.listed(product("Deodorant", "Nivea")))
        assertFalse(Shop.listed(product("Hajmola", "Dabur", categories = listOf("en:medicine"))))
        assertFalse(Shop.listed(product("Radiant Body Wash", "unilever")))
        assertTrue(Shop.listed(product("Himalaya Re-Hydrate Electrolyte Drink", "Himalaya", categories = listOf("en:beverages", "en:energy-drinks"))))
        assertFalse(Shop.listed(product("8903363000064 jeera", "")))
        assertEquals(Shelf.CHIPS, Shop.shelf(product("Papdi gathiya", "", categories = listOf("en:legumes", "en:pulses"))))
    }

    @Test fun railsDropDuplicatesAndOddBrands() {
        val a = product("Gems", "cadbury", code = "1")
        val b = product("Gems", "Cadbury", code = "2")
        val c = product("Cadbury Gems", "Cadbury is sold by", code = "3")
        val items = listOf(
            Alternative(c, Scoring.assess(c.copy(nutrients = Nutrients(0.0, 40.0, 10.0, 1.0)))),
            Alternative(a, Scoring.assess(a.copy(nutrients = Nutrients(0.0, 40.0, 10.0, 1.0)))),
            Alternative(b, Scoring.assess(b.copy(nutrients = Nutrients(0.0, 40.0, 10.0, 1.0)))),
        )
        assertEquals(listOf("1", "3"), Shop.dedupe(listOf(items[1], items[2], items[0])).map { it.product.barcode })
        val harmful = Shop.harmful(listOf(items[1], items[2], items[0]))
        assertEquals("Gems", harmful.first().product.name)
        assertFalse(harmful.any { it.product.brand == "Cadbury is sold by" })
    }

    @Test fun searchFindsByBrandNameBarcodeAndCategory() {
        val parle = product("Parle-G Biscuit", "Parle", categories = listOf("en:biscuits", "en:dry-biscuits"))
        assertTrue(Shop.matches(parle, "parle g"))
        assertTrue(Shop.matches(parle, "parle"))
        assertTrue(Shop.matches(parle, "biscuit"))
        assertTrue(Shop.matches(parle, "8901719134845"))
        assertFalse(Shop.matches(parle, "maggi"))
        assertTrue(Shop.relevance(parle, "parle g") < Shop.relevance(parle, "biscuit"))
    }

    @Test fun bundledCatalogueHasUsableShelvesAndSearch() {
        val text = GZIPInputStream(File("../app/src/main/assets/catalog.bin").inputStream()).bufferedReader().use { it.readText() }
        val products = Json.parseToJsonElement(text).jsonArray.mapNotNull { OffJson.parse(it.jsonObject) }
        val listed = products.filter(Shop::listed)
        val byShelf = listed.groupBy(Shop::shelf)
        val report = buildString {
            appendLine("listed ${listed.size} / ${products.size}, no shelf ${byShelf[null]?.size ?: 0}")
            Shelf.entries.forEach { s -> appendLine("${s.label}: ${byShelf[s]?.size ?: 0}") }
            val ranked = listed.map { it to Scoring.assess(it) }
            val pairs = ranked.map { Alternative(it.first, it.second) }
            appendLine("\nHARMFUL RAIL:")
            Shop.harmful(pairs).forEach { (p, a) -> appendLine("  ${a.score} ${p.name.take(45)} | ${p.brand.take(18)} | ${Shop.shelf(p)?.label} | high=${a.highWarnings} | img=${p.imageUrl != null}") }
            appendLine("\nGOOD RAIL:")
            Shop.goodPicks(pairs).forEach { (p, a) -> appendLine("  ${a.score} ${p.name.take(45)} | ${p.brand.take(18)} | ${Shop.shelf(p)?.label} | img=${p.imageUrl != null}") }
            appendLine("\nAVOID sample:")
            ranked.filter { it.second.verdict == Verdict.AVOID }.sortedWith(compareBy({ it.second.score }, { it.first.name })).take(25).forEach { (p, a) ->
                appendLine("  ${a.score} ${p.name.take(45)} | ${p.brand.take(18)} | ${Shop.shelf(p)?.label} | high=${a.highWarnings} | img=${p.imageUrl != null}")
            }
            appendLine("\nLIMIT with highs sample:")
            ranked.filter { it.second.verdict == Verdict.LIMIT && it.second.highWarnings.isNotEmpty() }.sortedWith(compareBy({ it.second.score }, { it.first.name })).take(25).forEach { (p, a) ->
                appendLine("  ${a.score} ${p.name.take(45)} | ${p.brand.take(18)} | ${Shop.shelf(p)?.label} | high=${a.highWarnings} | img=${p.imageUrl != null}")
            }
            appendLine("\nGOOD sample:")
            ranked.filter { it.second.verdict == Verdict.GOOD }.sortedWith(compareByDescending<Pair<Product, Assessment>> { it.second.score }.thenBy { it.first.name }).take(30).forEach { (p, a) ->
                appendLine("  ${a.score} ${p.name.take(45)} | ${p.brand.take(18)} | ${Shop.shelf(p)?.label} | img=${p.imageUrl != null}")
            }
            appendLine("\nNO SHELF sample:")
            (byShelf[null] ?: emptyList()).take(60).forEach { p ->
                appendLine("  ${p.name.take(45)} | ${p.brand.take(18)} | ${p.categories.takeLast(3)}")
            }
        }
        File("build/shop-report.txt").writeText(report)
        assertTrue("listed ${listed.size}", listed.size > 2200)
        assertTrue("no shelf ${byShelf[null]?.size}", (byShelf[null]?.size ?: 0) < listed.size / 5)
        Shelf.entries.forEach { s -> assertNotNull("empty shelf $s", byShelf[s]?.takeIf { it.isNotEmpty() }) }
        val parle = products.first { it.barcode == "8901719134845" }
        assertEquals(Shelf.BISCUITS, Shop.shelf(parle))
        assertTrue(listed.any { Shop.matches(it, "parle g") })
        assertTrue(listed.any { Shop.matches(it, "maggi") })
        assertTrue(listed.any { Shop.matches(it, "amul") })
        assertTrue(listed.none { it.name == "Test Apple" })
        val garbage = products.first { it.barcode == "8901764061189" }
        assertEquals(Verdict.UNKNOWN, Scoring.assess(garbage).verdict)
        assertTrue(Shop.harmful(listed.map { Alternative(it, Scoring.assess(it)) }).isNotEmpty())
        assertTrue(Shop.goodPicks(listed.map { Alternative(it, Scoring.assess(it)) }).all { it.assessment.verdict == Verdict.GOOD })
    }
}
