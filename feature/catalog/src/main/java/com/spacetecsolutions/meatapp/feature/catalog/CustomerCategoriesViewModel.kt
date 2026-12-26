package com.spacetecsolutions.meatapp.feature.catalog

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spacetecsolutions.meatapp.core.common.result.*
import com.spacetecsolutions.meatapp.core.domain.repository.CategoryRepository
import com.spacetecsolutions.meatapp.core.domain.repository.CustomerCartRepository
import com.spacetecsolutions.meatapp.core.domain.repository.ProductRepository
import com.spacetecsolutions.meatapp.core.domain.repository.CatalogContentRepository
import com.spacetecsolutions.meatapp.core.domain.service.CartBadgeStore
import com.spacetecsolutions.meatapp.core.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@HiltViewModel
class CustomerCategoriesViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
    private val categoryRepository: CategoryRepository,
    private val productRepository: ProductRepository,
    private val cartRepository: CustomerCartRepository,
    private val cartBadgeStore: CartBadgeStore,
    private val contentRepository: CatalogContentRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CustomerCategoriesUiState())
    val state = mutableState.asStateFlow()
    init {
        refreshCategories(initial = true)
        viewModelScope.launch {
            cartBadgeStore.quantity.collect { quantity ->
                mutableState.update { it.copy(cartQuantity = quantity) }
            }
        }
    }

    fun refresh() {
        if (state.value.selectedCategory == null) refreshCategories(initial = false)
        else if (state.value.selectedSubcategory == null && state.value.subcategories.isEmpty()) {
            state.value.selectedCategory?.let { selectCategory(it.id, it.name) }
        } else loadProducts(reset = true, showRefresh = true)
    }

    fun refreshCart() = viewModelScope.launch {
        when (val result = cartRepository.getCart()) {
            is AppResult.Success -> mutableState.update {
                it.copy(
                    cartQuantity = result.value.distinctItemCount,
                    cartQuantities = result.value.lines.fold(mutableMapOf<String, Int>()) { map, line ->
                        map[line.productId] = (map[line.productId] ?: 0) + line.quantity
                        line.variantId?.let { map["${line.productId}__$it"] = line.quantity }
                        map
                    },
                )
            }
            is AppResult.Failure -> Unit
        }
    }

    fun updateCategorySearch(value: String) = mutableState.update { it.copy(categorySearch = value) }

    fun selectCategory(categoryId: String, categoryName: String) = viewModelScope.launch {
        val category = state.value.categories.firstOrNull { it.id == categoryId }
            ?: ProductCategory(id = categoryId, name = categoryName)
        mutableState.update {
            it.copy(
                selectedCategory = category,
                subcategories = emptyList(), selectedSubcategory = null,
                loadingSubcategories = true,
                categorySearch = "",
                search = "",
                selectedSubtype = null,
                products = emptyList(),
                nextCursor = null,
                offline = false,
                error = null,
            )
        }
        when (val result = contentRepository.getSubcategories(categoryId, admin = false)) {
            is AppResult.Success -> {
                if (state.value.selectedCategory?.id != categoryId) return@launch
                if (result.value.isNotEmpty()) mutableState.update {
                    it.copy(loadingSubcategories = false,
                        subcategories = result.value.sortedBy(ProductSubcategory::sortOrder))
                } else {
                    mutableState.update { it.copy(loadingSubcategories = false) }
                    loadProducts(true)
                }
            }
            is AppResult.Failure -> {
                if (state.value.selectedCategory?.id != categoryId) return@launch
                mutableState.update { it.copy(loadingSubcategories = false) }
                loadProducts(true)
            }
        }
    }

    fun selectSubcategory(value: ProductSubcategory) {
        mutableState.update { it.copy(selectedSubcategory = value, products = emptyList(), nextCursor = null) }
        loadProducts(true)
    }
    fun showSubcategories() = mutableState.update { it.copy(selectedSubcategory = null, products = emptyList(), nextCursor = null) }

    fun searchAllProducts(query: String) {
        val term = query.trim()
        if (term.isEmpty()) return
        mutableState.update {
            it.copy(
                selectedCategory = ProductCategory(id = "", name = "Search Results"),
                categorySearch = "",
                search = term,
                selectedSubtype = null,
                products = emptyList(),
                nextCursor = null,
                offline = false,
                error = null,
            )
        }
        loadProducts(true)
    }

    fun showCategories() {
        mutableState.update {
            it.copy(
                selectedCategory = null,
                subcategories = emptyList(), selectedSubcategory = null,
                products = emptyList(),
                search = "",
                selectedSubtype = null,
                nextCursor = null,
                error = null,
            )
        }
    }

    fun openProduct(productId: String) = viewModelScope.launch {
        mutableState.update {
            it.copy(
                detailProductId = productId,
                detailLoading = true,
                selectedProduct = null,
                quantity = 1,
                selectedVariantId = null,
                offline = false,
                error = null,
            )
        }
        when (val result = productRepository.getCustomerProduct(productId)) {
            is AppResult.Success -> mutableState.update {
                it.copy(detailLoading = false, selectedProduct = result.value,
                    selectedVariantId = result.value.variants.firstOrNull()?.id)
            }
            is AppResult.Failure -> mutableState.update {
                it.copy(
                    detailLoading = false,
                    offline = result.error == AppError.Network || result.error == AppError.Offline,
                    error = result.error.displayMessage(context),
                )
            }
        }
    }

    fun retryProductDetails() = state.value.detailProductId?.let(::openProduct)

    fun closeProduct() = mutableState.update {
        it.copy(
            selectedProduct = null,
            detailProductId = null,
            detailLoading = false,
            quantity = 1,
            selectedVariantId = null,
            offline = false,
            error = null,
        )
    }

    fun changeQuantity(delta: Int) = mutableState.update { state ->
        val max = state.selectedProduct?.let(CustomerProductPolicy::maxQuantity) ?: 1
        state.copy(quantity = (state.quantity + delta).coerceIn(1, max))
    }

    fun selectVariant(variantId: String) = mutableState.update { it.copy(selectedVariantId = variantId, quantity = 1) }

    fun updateSearch(value: String) {
        mutableState.update { it.copy(search = value) }
    }

    fun updateSubtype(value: String?) = mutableState.update { it.copy(selectedSubtype = value) }

    fun loadMore() {
        if (!state.value.loadingMore && state.value.nextCursor != null) loadProducts(false)
    }

    fun addToCart(product: Product, variantId: String? = state.value.selectedVariantId) = viewModelScope.launch {
        if (!CustomerProductPolicy.canAddToCart(product) || product.id in state.value.addingProductIds) return@launch
        mutableState.update { it.copy(addingProductIds = it.addingProductIds + product.id) }
        val quantity = if (state.value.selectedProduct?.id == product.id) state.value.quantity else 1
        val lineKey = variantId?.let { "${product.id}__$it" } ?: product.id
        val previousQuantity = state.value.cartQuantities[lineKey] ?: 0
        when (val result = productRepository.addProductToCart(product.id, quantity, variantId)) {
            is AppResult.Success -> mutableState.update {
                it.copy(
                    cartQuantity = result.value.cartQuantity,
                    cartQuantities = it.cartQuantities +
                        (lineKey to previousQuantity + quantity) +
                        (product.id to ((it.cartQuantities[product.id] ?: 0) + quantity)),
                    addingProductIds = it.addingProductIds - product.id,
                    message = CategoryMessage("Product added to cart", true),
                )
            }
            is AppResult.Failure -> mutableState.update {
                it.copy(
                    addingProductIds = it.addingProductIds - product.id,
                    message = CategoryMessage(result.error.addToCartMessage(context), false),
                )
            }
        }
    }

    fun changeProductCartQuantity(product: Product, delta: Int) = viewModelScope.launch {
        if (product.id in state.value.addingProductIds) return@launch
        val current = state.value.cartQuantities[product.id] ?: 0
        if (current == 0 && delta > 0) {
            addToCart(product)
            return@launch
        }
        val next = current + delta
        mutableState.update { it.copy(addingProductIds = it.addingProductIds + product.id) }
        val result = if (next <= 0) cartRepository.remove(product.id)
        else cartRepository.setQuantity(product.id, next)
        when (result) {
            is AppResult.Success -> mutableState.update {
                val quantities = result.value.lines.fold(mutableMapOf<String, Int>()) { map, line ->
                    map[line.productId] = (map[line.productId] ?: 0) + line.quantity
                    line.variantId?.let { map["${line.productId}__$it"] = line.quantity }
                    map
                }
                it.copy(
                    cartQuantity = result.value.distinctItemCount,
                    cartQuantities = quantities,
                    addingProductIds = it.addingProductIds - product.id,
                    message = CategoryMessage(if (next <= 0) "Item removed from cart" else "Cart updated", true),
                )
            }
            is AppResult.Failure -> mutableState.update {
                it.copy(addingProductIds = it.addingProductIds - product.id,
                    message = CategoryMessage(result.error.addToCartMessage(context), false))
            }
        }
    }

    fun consumeMessage() = mutableState.update { it.copy(message = null) }

    private fun refreshCategories(initial: Boolean) = viewModelScope.launch {
        mutableState.update {
            it.copy(
                loading = initial && it.categories.isEmpty(),
                refreshing = !initial || it.categories.isNotEmpty(),
                offline = false,
                error = null,
            )
        }
        when (val result = categoryRepository.getActiveCategories()) {
            is AppResult.Success -> mutableState.update {
                it.copy(
                    loading = false,
                    refreshing = false,
                    offline = false,
                    categories = result.value.forCustomerDisplay(),
                )
            }
            is AppResult.Failure -> mutableState.update {
                val message = result.error.displayMessage(context)
                val offline = result.error == AppError.Network || result.error == AppError.Offline
                if (it.categories.isEmpty()) {
                    it.copy(loading = false, refreshing = false, offline = offline, error = message)
                } else {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        offline = offline,
                        error = null,
                        message = CategoryMessage(message, false),
                    )
                }
            }
        }
    }

    private fun loadProducts(reset: Boolean, showRefresh: Boolean = false) = viewModelScope.launch {
        val snapshot = state.value
        if (reset) mutableState.update {
            it.copy(
                loading = !showRefresh && it.products.isEmpty(),
                refreshing = showRefresh || it.products.isNotEmpty(),
                offline = false,
                error = null,
            )
        }
        else mutableState.update { it.copy(loadingMore = true) }
        val query = CustomerProductQuery(
            categoryId = snapshot.selectedCategory?.id?.takeIf(String::isNotBlank),
            subcategoryId = snapshot.selectedSubcategory?.id,
            search = "",
            filter = CustomerProductFilter.ALL,
            cursor = if (reset) null else snapshot.nextCursor,
            pageSize = 40,
        )
        when (val result = productRepository.getCustomerProducts(query)) {
            is AppResult.Success -> mutableState.update {
                if (it.selectedCategory?.id != snapshot.selectedCategory?.id ||
                    it.selectedSubcategory?.id != snapshot.selectedSubcategory?.id) return@update it
                val categoryId = snapshot.selectedCategory?.id?.takeIf(String::isNotBlank)
                val validProducts = result.value.products.validForCustomerCategory(categoryId)
                it.copy(
                    loading = false, refreshing = false, loadingMore = false, offline = false,
                    products = if (reset) validProducts else it.products + validProducts,
                    nextCursor = result.value.nextCursor,
                    cartQuantity = result.value.cartQuantity,
                    cartQuantities = result.value.cartQuantities,
                    offersEnabled = result.value.offersEnabled,
                )
            }
            is AppResult.Failure -> mutableState.update {
                val message = result.error.displayMessage(context)
                val offline = result.error == AppError.Network || result.error == AppError.Offline
                if (it.products.isEmpty()) {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        loadingMore = false,
                        offline = offline,
                        error = message,
                    )
                } else {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        loadingMore = false,
                        offline = offline,
                        error = null,
                        message = CategoryMessage(message, false),
                    )
                }
            }
        }
    }
}

private fun AppError.displayMessage(context: Context) = when (this) {
    AppError.Network, AppError.Offline -> context.getString(R.string.catalog_offline)
    AppError.NotFound -> context.getString(R.string.catalog_product_unavailable)
    is AppError.Validation -> message
    else -> context.getString(R.string.catalog_load_failed)
}

private fun AppError.addToCartMessage(context: Context) = when (this) {
    AppError.Network, AppError.Offline, AppError.Timeout ->
        context.getString(R.string.catalog_add_offline)
    AppError.Unauthorized -> context.getString(R.string.catalog_sign_in_to_add)
    AppError.NotFound -> context.getString(R.string.catalog_product_unavailable)
    is AppError.Validation -> message
    else -> context.getString(R.string.catalog_add_failed)
}
