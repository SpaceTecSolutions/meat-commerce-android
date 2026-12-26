package com.spacetecsolutions.meatapp.feature.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spacetecsolutions.meatapp.core.designsystem.component.*
import com.spacetecsolutions.meatapp.core.designsystem.icon.AppIcons
import com.spacetecsolutions.meatapp.core.designsystem.theme.AppDimensions
import com.spacetecsolutions.meatapp.core.designsystem.theme.AppSpacing
import com.spacetecsolutions.meatapp.core.designsystem.theme.CustomerCommerceTokens as T
import com.spacetecsolutions.meatapp.core.model.Product

@Composable
fun CustomerProductDetails(
    product: Product?, loading: Boolean, offline: Boolean, error: String?,
    quantity: Int, adding: Boolean, onBack: () -> Unit, onRetry: () -> Unit,
    onQuantity: (Int) -> Unit, onAdd: () -> Unit, onVariant: (String) -> Unit = {},
    selectedVariantLabel: String? = null, selectedVariantId: String? = null,
    inCart: Boolean = false, onCart: () -> Unit = {},
) {
    when {
        loading -> ProductDetailState(onBack, ContentState.Loading)
        product == null -> ProductDetailState(onBack,
            if (offline) ContentState.Offline(description = error)
            else ContentState.Error(description = error ?: "This product is no longer available"), onRetry)
        else -> ProductDetailContent(product, quantity, adding, onBack, onQuantity, onAdd, inCart, onCart, onVariant, selectedVariantLabel, selectedVariantId)
    }
}

@Composable
private fun ProductDetailState(onBack: () -> Unit, state: ContentState, onRetry: () -> Unit = {}) {
    Column(Modifier.fillMaxSize()) {
        AppBackTopBar(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_product_details_0357f90), onBack)
        ContentStateView(state, onAction = onRetry)
    }
}

@Composable
private fun ProductDetailContent(
    product: Product, quantity: Int, adding: Boolean, onBack: () -> Unit,
    onQuantity: (Int) -> Unit, onAdd: () -> Unit, inCart: Boolean, onCart: () -> Unit,
    onVariant: (String) -> Unit, selectedVariantLabel: String?, selectedVariantId: String?,
) {
    Box(Modifier.fillMaxSize().background(color = T.surface), contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.fillMaxWidth().widthIn(max = 520.dp),
                contentPadding = PaddingValues(bottom = 112.dp)) {
                item(key = "product-details") {
                    Column {
                        ProductImageCarousel(product.imageUrls, product.name, onBack)
                        Surface(Modifier.fillMaxWidth().offset(y = (-20).dp),
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            color = T.surface) {
                            ProductDetailInformation(product, quantity, onQuantity, onVariant, selectedVariantLabel, selectedVariantId)
                        }
                    }
                }
            }
        Box(Modifier.align(Alignment.BottomCenter)) {
            AddToCartBar(product, quantity, adding, if (inCart) onCart else onAdd, inCart)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProductDetailInformation(product: Product, quantity: Int,
    onQuantity: (Int) -> Unit, onVariant: (String) -> Unit, selectedVariantLabel: String?, selectedVariantId: String?) {
    val available = CustomerProductPolicy.canAddToCart(product)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Surface(Modifier.align(Alignment.CenterHorizontally).padding(top = 15.dp, bottom = 14.dp)
            .size(width = 39.dp, height = 4.dp), shape = RoundedCornerShape(50), color = T.border) {}
        Spacer(Modifier.height(4.dp))
        Text(product.name, style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold, color = T.ink)
        Spacer(Modifier.height(4.dp))
        ProductRatingAndUnit(product)
        if (product.variants.size > 1) {
            Spacer(Modifier.height(12.dp))
            Text(androidx.compose.ui.res.stringResource(R.string.ui_select_pack_size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = T.ink)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                product.variants.forEach { variant ->
                    val selected = variant.id == selectedVariantId
                    val price = variant.offerPriceMinor?.takeIf { it > 0 && it < variant.priceMinor }
                        ?: variant.priceMinor
                    Surface(
                        onClick = { onVariant(variant.id) },
                        modifier = Modifier.width(112.dp).height(72.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) Color(0xFFF2FFF5) else T.surface,
                        border = BorderStroke(1.5.dp, if (selected) Color(0xFF16A34A) else T.border),
                    ) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp)) {
                            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(variant.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = T.ink)
                                Text(formatProductMoney(price), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = T.ink)
                            }
                            if (selected) Surface(Modifier.align(Alignment.TopEnd).size(18.dp), shape = CircleShape, color = Color(0xFF16A34A)) {
                                Icon(AppIcons.Check, contentDescription = null, tint = Color.White,
                                    modifier = Modifier.align(Alignment.Center).size(12.dp))
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(17.dp))
        if (product.variants.isEmpty()) ProductPriceBlock(product)
        else Text(androidx.compose.ui.res.stringResource(R.string.ui_inclusive_of_taxes),
            style = MaterialTheme.typography.bodySmall, color = T.muted,
            modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(17.dp))
        HorizontalDivider(color = T.border)
        if (product.attributes.isNotEmpty()) {
            FlowRow(Modifier.fillMaxWidth().padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                product.attributes.entries.forEach { ProductAttributeChip(it.productAttributeLabel()) }
            }
            HorizontalDivider(color = T.border)
        }
        if (product.description.isNotBlank()) {
            Spacer(Modifier.height(17.dp))
            Text(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_about_4012d26), style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold, color = T.ink)
            Spacer(Modifier.height(7.dp))
            Text(product.description, style = MaterialTheme.typography.bodyMedium, color = T.muted)
            Spacer(Modifier.height(18.dp))
        } else Spacer(Modifier.height(18.dp))
        ProductQuantitySelector(product, quantity, available, onQuantity, selectedVariantLabel)
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun ProductAvailabilityRow(product: Product, available: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(50),
            color = if (available) T.green.copy(alpha = .08f) else T.rose) {
            Text(if (available) androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_in_stock_product_stockquantity_cleanproductqu_2cec3b5, product.stockQuantity.cleanProductQuantity()) else androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_out_of_stock_bc67a8a), Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                color = if (available) T.green else T.red)
        }
        Spacer(Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(6.dp), color = T.soft,
            border = BorderStroke(1.dp, T.border)) {
            Text(androidx.compose.ui.res.stringResource(com.spacetecsolutions.meatapp.feature.catalog.R.string.ui_per_product_unit_shortlabel_uppercase_f97f212, product.unit.shortLabel().uppercase()),
                Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold, color = T.muted)
        }
    }
}
