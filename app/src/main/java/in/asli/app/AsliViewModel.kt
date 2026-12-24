package `in`.asli.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import `in`.asli.app.data.Lookup
import `in`.asli.core.Alternative
import `in`.asli.core.Alternatives
import `in`.asli.core.Assessment
import `in`.asli.core.Concern
import `in`.asli.core.PersonalAlert
import `in`.asli.core.Product
import `in`.asli.core.Profile
import `in`.asli.core.Scoring
import `in`.asli.core.Shelf
import `in`.asli.core.Shop
import `in`.asli.core.Verdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Scored(val product: Product, val assessment: Assessment)

/** One pack on the shop shelves, with the personal flags for the current profile. */
data class ShopItem(
    val product: Product,
    val assessment: Assessment,
    val shelf: Shelf?,
    val alerts: List<PersonalAlert>,
)

data class ShopState(
    val loading: Boolean = true,
    val items: List<ShopItem> = emptyList(),
    val harmful: List<ShopItem> = emptyList(),
    val good: List<ShopItem> = emptyList(),
    val personal: List<ShopItem> = emptyList(),
    val flaggedCount: Int = 0,
)

sealed interface ProductUi {
    data object Loading : ProductUi
    data object NotFound : ProductUi
    data object Offline : ProductUi
    data class Ready(
        val product: Product,
        val assessment: Assessment,
        val fromUser: Boolean,
        val alternatives: List<Alternative> = emptyList(),
    ) : ProductUi
}

class AsliViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as AsliApp).repository
    val canShare get() = repo.canShare

    /** Keyed by barcode so going back from a suggested product shows the earlier one, not the latest. */
    private val _products = MutableStateFlow<Map<String, ProductUi>>(emptyMap())
    val products = _products.asStateFlow()
    private val jobs = mutableMapOf<String, Job>()

    val concerns = repo.concerns.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val history = repo.history()
        .map { list -> list.map { Scored(it, Scoring.assess(it)) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Catalogue work that does not depend on the profile: scored packs and the two storefront rails. */
    private data class Base(
        val loading: Boolean = true,
        val scored: List<Scored> = emptyList(),
        val harmful: List<Scored> = emptyList(),
        val good: List<Scored> = emptyList(),
    )

    private val base = MutableStateFlow(Base())
    val shop: StateFlow<ShopState> = combine(base, repo.concerns) { b, concerns ->
        if (b.loading) ShopState()
        else {
            val items = b.scored.map { s ->
                ShopItem(
                    product = s.product,
                    assessment = s.assessment,
                    shelf = Shop.shelf(s.product),
                    alerts = Profile.alerts(s.product, s.assessment, concerns),
                )
            }
            val byCode = items.associateBy { it.product.barcode }
            val flagged = items.filter { it.alerts.isNotEmpty() }
            val flaggedByCode = flagged.associateBy { it.product.barcode }
            val personal = if (concerns.isEmpty()) emptyList() else Shop.pick(
                flagged.map { Alternative(it.product, it.assessment) }.sortedWith(
                    compareBy<Alternative>(
                        { personalRank(it.assessment.verdict) },
                        { it.assessment.score ?: Int.MAX_VALUE },
                        { if (it.product.imageUrl == null) 1 else 0 },
                        { it.product.name.lowercase() },
                        { it.product.barcode },
                    )
                ),
                10,
            ).mapNotNull { flaggedByCode[it.product.barcode] }
            ShopState(
                loading = false,
                items = items,
                harmful = b.harmful.mapNotNull { byCode[it.product.barcode] },
                good = b.good.mapNotNull { byCode[it.product.barcode] },
                personal = personal,
                flaggedCount = flagged.size,
            )
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ShopState())

    init {
        // Parse and score the bundled catalogue in one pass, off the main thread.
        viewModelScope.launch {
            val all = repo.catalogue().values
            val prepared = withContext(Dispatchers.Default) {
                val listed = all.asSequence().filter(Shop::listed).toList()
                // Score in small chunks across the worker pool, then put the best packs first.
                val scoredItems = coroutineScope {
                    listed.chunked(128).map { chunk ->
                        async { chunk.map { Scored(it, Scoring.assess(it)) } }
                    }.awaitAll().flatten()
                }
                val sorted = scoredItems.sortedWith(
                    compareBy<Scored>(
                        { Shop.shelfRank(it.assessment.verdict) },
                        { -(it.assessment.score ?: -1) },
                        { if (it.product.imageUrl == null) 1 else 0 },
                        { if (it.product.brand.isBlank()) 1 else 0 },
                        { it.product.name.lowercase() },
                        { it.product.barcode },
                    )
                )
                val deduped = Shop.dedupeBy(sorted, Scored::product)
                val byCode = deduped.associateBy { it.product.barcode }
                val alternatives = deduped.map { Alternative(it.product, it.assessment) }
                Base(
                    loading = false,
                    scored = deduped,
                    harmful = Shop.harmful(alternatives).mapNotNull { byCode[it.product.barcode] },
                    good = Shop.goodPicks(alternatives).mapNotNull { byCode[it.product.barcode] },
                )
            }
            base.value = prepared
        }
    }

    private fun personalRank(v: Verdict): Int = when (v) {
        Verdict.AVOID -> 0
        Verdict.LIMIT -> 1
        Verdict.UNKNOWN -> 2
        Verdict.OKAY -> 3
        Verdict.GOOD -> 4
        Verdict.NOT_RATED -> 5
    }

    fun load(barcode: String) {
        jobs[barcode]?.cancel()
        if (_products.value[barcode] !is ProductUi.Ready) set(barcode, ProductUi.Loading)
        jobs[barcode] = viewModelScope.launch {
            repo.lookup(barcode).collect { result ->
                when (result) {
                    is Lookup.NotFound -> set(barcode, ProductUi.NotFound)
                    is Lookup.Offline -> set(barcode, ProductUi.Offline)
                    is Lookup.Found -> {
                        val assessment = withContext(Dispatchers.Default) { Scoring.assess(result.product) }
                        set(barcode, ProductUi.Ready(result.product, assessment, result.fromUser))
                        repo.markViewed(result.product)
                        val pool = repo.catalogue().values
                        val better = withContext(Dispatchers.Default) {
                            Alternatives.find(result.product, assessment.score, pool)
                        }
                        set(barcode, ProductUi.Ready(result.product, assessment, result.fromUser, better))
                    }
                }
            }
        }
    }

    private fun set(barcode: String, state: ProductUi) = _products.update { it + (barcode to state) }

    suspend fun existing(barcode: String): Product? =
        (_products.value[barcode] as? ProductUi.Ready)?.product ?: repo.catalogue()[barcode]

    suspend fun saveLabel(product: Product, share: Boolean): Boolean? {
        repo.saveUserLabel(product)
        _products.update { it - product.barcode }
        return if (share) repo.share(product, Scoring.isDrink(product)) else null
    }

    fun discardLabel(barcode: String) = viewModelScope.launch {
        repo.discardUserLabel(barcode)
        _products.update { it - barcode }
        load(barcode)
    }

    fun toggle(concern: Concern) = viewModelScope.launch { repo.toggleConcern(concern) }

    fun clearHistory() = viewModelScope.launch { repo.clearHistory() }
}
