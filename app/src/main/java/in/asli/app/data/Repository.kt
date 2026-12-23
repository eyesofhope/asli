package `in`.asli.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import `in`.asli.app.BuildConfig
import `in`.asli.core.Barcode
import `in`.asli.core.Concern
import `in`.asli.core.OffJson
import `in`.asli.core.Product
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private val Context.settings by preferencesDataStore("settings")

sealed interface Lookup {
    data class Found(val product: Product, val fromUser: Boolean) : Lookup
    data object NotFound : Lookup
    data object Offline : Lookup
}

class Repository(private val context: Context) {
    private val dao = AsliDatabase.open(context).products()
    private val http = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).callTimeout(10, TimeUnit.SECONDS).build()
    private val backendHttp = http.newBuilder().connectTimeout(1500, TimeUnit.MILLISECONDS).callTimeout(6, TimeUnit.SECONDS).build()
    private val backend = BuildConfig.BACKEND_URL.trimEnd('/')
    val canShare: Boolean get() = backend.isNotEmpty()

    private val catalogueLock = Mutex()
    private var catalogueCache: Map<String, Product>? = null

    /** Snapshot of popular Indian products shipped with the app, so a scan works with no signal. */
    suspend fun catalogue(): Map<String, Product> = catalogueLock.withLock {
        catalogueCache ?: withContext(Dispatchers.IO) {
            val text = GZIPInputStream(context.assets.open("catalog.bin")).bufferedReader().use { it.readText() }
            Json.parseToJsonElement(text).jsonArray
                .mapNotNull { OffJson.parse(it.jsonObject) }
                .associateBy { Barcode.normalise(it.barcode) }
        }.also { catalogueCache = it }
    }

    private fun decode(row: ProductRow) = OffJson.parse(Json.parseToJsonElement(row.json).jsonObject)

    private fun encode(p: Product) = OffJson.write(p).toString()

    /** Emits what the phone already knows straight away, then a fresher copy if the network has one. */
    fun lookup(barcode: String): Flow<Lookup> = flow {
        val row = dao.get(barcode)
        val local = row?.let(::decode)
        if (row != null && local != null && row.fromUser) {
            emit(Lookup.Found(local, fromUser = true))
            return@flow
        }
        val known = local ?: catalogue()[barcode]
        if (known != null) emit(Lookup.Found(known, fromUser = false))
        if (row != null && System.currentTimeMillis() - row.fetchedAt < CACHE_MS) return@flow
        if (!Barcode.isValidGtin(barcode)) {
            if (known == null) emit(Lookup.NotFound)
            return@flow
        }
        when (val remote = remote(barcode)) {
            is Lookup.Found -> {
                val current = dao.get(barcode)
                if (current?.fromUser == true) return@flow
                dao.put(ProductRow(barcode, encode(remote.product), System.currentTimeMillis(), current?.viewedAt ?: 0, false))
                if (remote.product != known) emit(remote)
            }
            else -> if (known == null) emit(remote)
        }
    }.flowOn(Dispatchers.IO)

    private fun remote(barcode: String): Lookup {
        if (backend.isNotEmpty()) {
            val viaBackend = fetch(backendHttp, "$backend/v1/products/$barcode", barcode)
            if (viaBackend != Lookup.Offline) return viaBackend
        }
        return fetch(http, "https://world.openfoodfacts.org/api/v3/product/$barcode?fields=$FIELDS", barcode)
    }

    private fun fetch(client: OkHttpClient, url: String, barcode: String): Lookup = try {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            when {
                response.code == 404 -> Lookup.NotFound
                !response.isSuccessful -> Lookup.Offline
                else -> {
                    val body = Json.parseToJsonElement(response.body.string()).jsonObject
                    val json = body["product"] as? JsonObject
                    val source = (body["source"] as? JsonPrimitive)?.contentOrNull ?: "Open Food Facts"
                    val product = json?.let { OffJson.parse(JsonObject(it + ("code" to JsonPrimitive(barcode))), source) }
                    if (product == null) Lookup.NotFound else Lookup.Found(product, fromUser = false)
                }
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        Lookup.Offline
    } catch (e: IllegalArgumentException) {
        // Malformed JSON, e.g. a captive portal page.
        Lookup.Offline
    }

    suspend fun markViewed(product: Product) {
        val row = dao.get(product.barcode)
        val now = System.currentTimeMillis()
        dao.put(row?.copy(viewedAt = now) ?: ProductRow(product.barcode, encode(product), 0, now, false))
    }

    suspend fun saveUserLabel(product: Product) {
        val now = System.currentTimeMillis()
        dao.put(ProductRow(product.barcode, encode(product), now, now, true))
    }

    suspend fun discardUserLabel(barcode: String) = dao.delete(barcode)

    /** Sends a label to the review queue. Returns false if it could not be delivered. */
    suspend fun share(product: Product, isDrink: Boolean): Boolean = withContext(Dispatchers.IO) {
        if (backend.isEmpty() || !Barcode.isValidGtin(product.barcode)) return@withContext false
        val n = product.nutrients
        val body = buildJsonObject {
            put("barcode", Barcode.normalise(product.barcode))
            put("name", product.name.take(120))
            put("brand", product.brand.take(80))
            put("quantity", product.quantity.take(40))
            put("ingredients", product.ingredientsText.take(3000))
            put("is_drink", isDrink)
            n.energyKcal?.let { put("energy_kcal", it) }
            n.sugarG?.let { put("sugar_g", it) }
            n.satFatG?.let { put("sat_fat_g", it) }
            n.sodiumMg?.let { put("sodium_mg", it) }
            n.totalFatG?.let { put("total_fat_g", it) }
            n.transFatG?.let { put("trans_fat_g", it) }
            n.carbsG?.let { put("carbs_g", it) }
            n.proteinG?.let { put("protein_g", it) }
            n.fibreG?.let { put("fibre_g", it) }
        }.toString()
        try {
            val request = Request.Builder().url("$backend/v1/submissions")
                .post(body.toRequestBody("application/json".toMediaType())).build()
            backendHttp.newCall(request).execute().use { it.isSuccessful }
        } catch (e: IOException) {
            false
        }
    }

    fun history(): Flow<List<Product>> = dao.history().map { rows -> rows.mapNotNull(::decode) }.flowOn(Dispatchers.Default)

    suspend fun clearHistory() = dao.clearHistory()

    private val concernsKey = stringSetPreferencesKey("concerns")

    val concerns: Flow<Set<Concern>> = context.settings.data.map { prefs ->
        prefs[concernsKey].orEmpty().mapNotNull { name -> Concern.entries.firstOrNull { it.name == name } }.toSet()
    }

    suspend fun toggleConcern(concern: Concern) {
        context.settings.edit {
            val current = it[concernsKey].orEmpty()
            it[concernsKey] = if (concern.name in current) current - concern.name else current + concern.name
        }
    }

    private companion object {
        const val CACHE_MS = 24 * 60 * 60 * 1000L
        const val USER_AGENT = "Asli/0.1 (Android food label scanner)"
        const val FIELDS = "code,product_name,brands,quantity,categories_tags,ingredients_text,ingredients_text_en," +
            "additives_tags,allergens_tags,nutriments,nova_group,image_front_url"
    }
}
