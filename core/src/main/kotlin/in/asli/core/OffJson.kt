package `in`.asli.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Reads and writes Open Food Facts' product shape, used by the API, the backend, the bundled catalogue and local storage. */
object OffJson {
    private fun JsonElement?.string() = (this as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    private fun JsonElement?.number() = (this as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.takeIf { it.isFinite() }
    private fun JsonElement?.strings() = (this as? JsonArray)?.map { it.string() }?.filter { it.isNotEmpty() }.orEmpty()

    /** Returns null when there is no barcode to key the product on. */
    fun parse(o: JsonObject, source: String = "Open Food Facts"): Product? {
        val code = o["code"].string().ifEmpty { return null }
        val n = o["nutriments"] as? JsonObject ?: JsonObject(emptyMap())
        fun value(key: String) = n[key].number()
        return Product(
            barcode = code,
            name = o["product_name"].string().ifEmpty { "Unnamed product" },
            brand = o["brands"].string().substringBefore(','),
            quantity = o["quantity"].string(),
            imageUrl = o["image_front_url"].string().ifEmpty { null },
            categories = o["categories_tags"].strings(),
            ingredientsText = o["ingredients_text_en"].string().ifEmpty { o["ingredients_text"].string() }.replace("_", ""),
            additiveCodes = o["additives_tags"].strings().map(Additives::canonical).distinct(),
            allergens = o["allergens_tags"].strings(),
            nutrients = Nutrients(
                energyKcal = value("energy-kcal_100g"),
                sugarG = value("sugars_100g"),
                satFatG = value("saturated-fat_100g"),
                sodiumMg = value("sodium_100g")?.times(1000),
                totalFatG = value("fat_100g"),
                transFatG = value("trans-fat_100g"),
                carbsG = value("carbohydrates_100g"),
                proteinG = value("proteins_100g"),
                fibreG = value("fiber_100g"),
            ),
            novaGroup = o["nova_group"].number()?.toInt(),
            source = o["asli_source"].string().ifEmpty { source },
        )
    }

    fun write(p: Product): JsonObject = buildJsonObject {
        put("code", p.barcode)
        put("product_name", p.name)
        put("brands", p.brand)
        put("quantity", p.quantity)
        p.imageUrl?.let { put("image_front_url", it) }
        put("categories_tags", buildJsonArray { p.categories.forEach { add(JsonPrimitive(it)) } })
        put("ingredients_text", p.ingredientsText)
        put("additives_tags", buildJsonArray { p.additiveCodes.forEach { add(JsonPrimitive(it)) } })
        put("allergens_tags", buildJsonArray { p.allergens.forEach { add(JsonPrimitive(it)) } })
        p.novaGroup?.let { put("nova_group", it) }
        put("asli_source", p.source)
        put("nutriments", buildJsonObject {
            val n = p.nutrients
            listOf(
                "energy-kcal_100g" to n.energyKcal, "sugars_100g" to n.sugarG, "saturated-fat_100g" to n.satFatG,
                "sodium_100g" to n.sodiumMg?.div(1000), "fat_100g" to n.totalFatG, "trans-fat_100g" to n.transFatG,
                "carbohydrates_100g" to n.carbsG, "proteins_100g" to n.proteinG, "fiber_100g" to n.fibreG,
            ).forEach { (k, v) -> if (v != null) put(k, v) }
        })
    }
}
