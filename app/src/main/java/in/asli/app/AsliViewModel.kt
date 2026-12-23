package `in`.asli.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import `in`.asli.app.data.Lookup
import `in`.asli.core.Alternative
import `in`.asli.core.Alternatives
import `in`.asli.core.Assessment
import `in`.asli.core.Concern
import `in`.asli.core.Product
import `in`.asli.core.Scoring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Scored(val product: Product, val assessment: Assessment)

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

    init {
        // Parse the bundled catalogue before the first scan needs it.
        viewModelScope.launch { repo.catalogue() }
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
