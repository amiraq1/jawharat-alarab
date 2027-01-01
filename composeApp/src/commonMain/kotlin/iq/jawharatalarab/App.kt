package iq.jawharatalarab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import iq.jawharatalarab.core.config.AppConfig
import iq.jawharatalarab.core.format.IqdFormatter
import iq.jawharatalarab.core.format.displayPricing
import iq.jawharatalarab.core.format.formatCardPrice
import iq.jawharatalarab.core.platform.TurnstileChallengeWidget
import iq.jawharatalarab.core.platform.openExternalUrl
import iq.jawharatalarab.data.ProductDto
import iq.jawharatalarab.data.ProductVariantDto
import iq.jawharatalarab.ui.AppTab
import iq.jawharatalarab.ui.ShopUiState
import iq.jawharatalarab.ui.ShopViewModel
import iq.jawharatalarab.ui.theme.EmeraldOk
import iq.jawharatalarab.ui.theme.GoldAccent
import iq.jawharatalarab.ui.theme.JawharatAlArabTheme
import iq.jawharatalarab.ui.theme.MutedStone

@Composable
fun App() {
    val viewModel = remember { ShopViewModel() }
    DisposableEffect(viewModel) {
        onDispose { viewModel.dispose() }
    }

    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        JawharatAlArabTheme {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (state.selectedProductId == null && !state.inCheckout) {
                        NavigationBar {
                            NavigationBarItem(
                                selected = state.activeTab == AppTab.HOME,
                                onClick = { viewModel.selectTab(AppTab.HOME) },
                                icon = { Icon(Icons.Default.Home, contentDescription = "الرئيسية") },
                                label = { Text("الرئيسية") }
                            )
                            NavigationBarItem(
                                selected = state.activeTab == AppTab.FAVORITES,
                                onClick = { viewModel.selectTab(AppTab.FAVORITES) },
                                icon = { Icon(Icons.Default.Favorite, contentDescription = "المفضلة") },
                                label = { Text("المفضلة") }
                            )
                            NavigationBarItem(
                                selected = state.activeTab == AppTab.CART,
                                onClick = { viewModel.selectTab(AppTab.CART) },
                                icon = {
                                    BadgedBox(badge = {
                                        val count = state.cart.sumOf { it.qty }
                                        if (count > 0) Badge { Text("$count") }
                                    }) {
                                        Icon(Icons.Default.ShoppingCart, contentDescription = "السلة")
                                    }
                                },
                                label = { Text("السلة") }
                            )
                            NavigationBarItem(
                                selected = state.activeTab == AppTab.ORDERS,
                                onClick = { viewModel.selectTab(AppTab.ORDERS) },
                                icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "طلباتي") },
                                label = { Text("طلباتي") }
                            )
                        }
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    val activeProduct = state.products.firstOrNull { it.id == state.selectedProductId }
                    when {
                        activeProduct != null -> ProductDetailView(
                            product = activeProduct,
                            isFavorite = activeProduct.id in state.favorites,
                            onBack = viewModel::closeProduct,
                            onToggleFav = { viewModel.toggleFavorite(activeProduct.id) },
                            onAddToCart = { variant -> viewModel.addToCart(activeProduct, variant) }
                        )
                        state.inCheckout -> CheckoutView(
                            state = state,
                            onBack = viewModel::closeCheckout,
                            onReloadAreas = viewModel::loadInitialData,
                            onCaptchaError = { viewModel.showMessage("تعذّر تحميل التحقق الأمني، أعد المحاولة") },
                            onSubmit = { name, phone, fulfillment, areaId, address, token ->
                                viewModel.submitOrder(name, phone, fulfillment, areaId, address, token)
                            }
                        )
                        state.activeTab == AppTab.HOME -> HomeView(
                            state = state,
                            onCategoryClick = viewModel::setCategory,
                            onSearchChange = viewModel::setSearchQuery,
                            onProductClick = viewModel::openProduct,
                            onToggleFav = viewModel::toggleFavorite
                        )
                        state.activeTab == AppTab.FAVORITES -> FavoritesView(
                            state = state,
                            onProductClick = viewModel::openProduct
                        )
                        state.activeTab == AppTab.CART -> CartView(
                            state = state,
                            onQtyChange = viewModel::updateCartQty,
                            onCheckout = viewModel::openCheckout
                        )
                        state.activeTab == AppTab.ORDERS -> OrdersView(
                            state = state,
                            onRefresh = viewModel::refreshSavedOrders
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeView(
    state: ShopUiState,
    onCategoryClick: (String?) -> Unit,
    onSearchChange: (String) -> Unit,
    onProductClick: (String) -> Unit,
    onToggleFav: (String) -> Unit
) {
    val filtered = remember(state.products, state.selectedCategoryId, state.searchQuery) {
        val q = state.searchQuery.trim().lowercase()
        state.products.filter { p ->
            (state.selectedCategoryId == null || p.categoryId == state.selectedCategoryId) &&
                (q.isEmpty() || p.nameAr.lowercase().contains(q))
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("جوهرة العرب — ${state.activeBranch?.nameAr ?: "فرع حي الوفاء"}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = if (state.isDemoMode) "وضع تجريبي محلي (اربط Supabase للتشغيل الفعلي)" else "النجف الأشرف • الدفع عند الاستلام",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedStone
                )
            }
        }
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("ابحث عن قطعة ملابس...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = state.selectedCategoryId == null,
                        onClick = { onCategoryClick(null) },
                        label = { Text("الكل") }
                    )
                }
                items(state.categories) { cat ->
                    FilterChip(
                        selected = state.selectedCategoryId == cat.id,
                        onClick = { onCategoryClick(cat.id) },
                        label = { Text(cat.nameAr) }
                    )
                }
            }
        }
        if (state.isLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                Text(
                    text = "لا توجد نتائج مطابقة للبحث",
                    color = MutedStone,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp)
                )
            }
        } else {
            items(filtered, key = { it.id }) { product ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onProductClick(product.id) },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(76.dp).clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFECE6DC)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (product.mainImageUrl.isNotBlank()) {
                                AsyncImage(
                                    model = product.mainImageUrl,
                                    contentDescription = product.nameAr,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text("ملابس", style = MaterialTheme.typography.labelSmall, color = MutedStone)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!product.badgeAr.isNullOrBlank()) {
                                Text(product.badgeAr, style = MaterialTheme.typography.labelSmall, color = EmeraldOk, fontWeight = FontWeight.Bold)
                            }
                            Text(product.nameAr, fontWeight = FontWeight.Bold)
                            val pricing = remember(product) { product.displayPricing() }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(formatCardPrice(pricing), color = GoldAccent, fontWeight = FontWeight.ExtraBold)
                                product.compareAtPriceIqd?.let { oldPrice ->
                                    Text(
                                        IqdFormatter.format(oldPrice),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedStone,
                                        textDecoration = TextDecoration.LineThrough
                                    )
                                }
                            }
                            Text(
                                text = if (pricing.isOutOfStock) "نفذت الكمية حالياً" else "${product.variants.count { it.stockQty > 0 }} مقاسات متوفرة",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (pricing.isOutOfStock) Color(0xFFE11D48) else MutedStone
                            )
                        }
                        IconButton(onClick = { onToggleFav(product.id) }) {
                            Icon(
                                imageVector = if (product.id in state.favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "المفضلة",
                                tint = if (product.id in state.favorites) Color(0xFFE11D48) else MutedStone
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductDetailView(
    product: ProductDto,
    isFavorite: Boolean,
    onBack: () -> Unit,
    onToggleFav: () -> Unit,
    onAddToCart: (ProductVariantDto) -> Unit
) {
    var selectedVariantId by remember(product.id) {
        mutableStateOf(product.variants.firstOrNull { it.stockQty > 0 }?.id ?: product.variants.firstOrNull()?.id)
    }
    val selectedVariant = product.variants.firstOrNull { it.id == selectedVariantId }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
            Text("تفاصيل المنتج", fontWeight = FontWeight.Bold)
            IconButton(onClick = onToggleFav) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "المفضلة",
                    tint = if (isFavorite) Color(0xFFE11D48) else MutedStone
                )
            }
        }
        // Scroll the details so small screens never clip the description or the CTA.
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val previewImg = selectedVariant?.imageUrl?.takeIf { it.isNotBlank() } ?: product.mainImageUrl
            if (previewImg.isNotBlank()) {
                AsyncImage(
                    model = previewImg,
                    contentDescription = product.nameAr,
                    modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(16.dp))
                )
            }
            if (!product.badgeAr.isNullOrBlank()) {
                Text(product.badgeAr, color = EmeraldOk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
            }
            Text(product.nameAr, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(IqdFormatter.format(selectedVariant?.priceOverrideIqd ?: product.basePriceIqd), style = MaterialTheme.typography.titleLarge, color = GoldAccent, fontWeight = FontWeight.ExtraBold)
                product.compareAtPriceIqd?.let { oldPrice ->
                    Text(IqdFormatter.format(oldPrice), color = MutedStone, textDecoration = TextDecoration.LineThrough)
                }
            }
            Text(product.descriptionAr, color = MutedStone)

            Text("اختر اللون والمقاس:", fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(product.variants, key = { it.id }) { v ->
                    FilterChip(
                        selected = v.id == selectedVariantId,
                        enabled = v.stockQty > 0,
                        onClick = { selectedVariantId = v.id },
                        label = { Text("${v.colorNameAr} • ${v.sizeLabel}" + if (v.stockQty <= 0) " (نفذ)" else "") }
                    )
                }
            }
            selectedVariant?.let { v ->
                Text(
                    text = if (v.stockQty > 0) "الكمية المتاحة في فرع حي الوفاء: ${v.stockQty}" else "نفذت الكمية لهذا المقاس",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (v.stockQty > 0) EmeraldOk else Color(0xFFE11D48),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Button(
            onClick = { selectedVariant?.let(onAddToCart) },
            enabled = selectedVariant != null && selectedVariant.stockQty > 0,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("أضف إلى السلة")
        }
    }
}

@Composable
private fun FavoritesView(state: ShopUiState, onProductClick: (String) -> Unit) {
    val favs = state.products.filter { it.id in state.favorites }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("المفضلة (${favs.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        items(favs, key = { it.id }) { p ->
            val pricing = remember(p) { p.displayPricing() }
            Card(modifier = Modifier.fillMaxWidth().clickable { onProductClick(p.id) }) {
                Column(Modifier.padding(14.dp)) {
                    Text(p.nameAr, fontWeight = FontWeight.Bold)
                    Text(formatCardPrice(pricing), color = GoldAccent)
                }
            }
        }
    }
}

@Composable
private fun CartView(
    state: ShopUiState,
    onQtyChange: (String, Int) -> Unit,
    onCheckout: () -> Unit
) {
    val subtotal = state.cart.sumOf { it.unitPriceIqd * it.qty }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("سلة التسوق", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (state.cart.isEmpty()) {
            Text("السلة فارغة حالياً.", color = MutedStone)
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.cart, key = { it.variantId }) { item ->
                    Card(shape = RoundedCornerShape(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.productNameAr, fontWeight = FontWeight.Bold)
                                Text("${item.colorNameAr} • مقاس ${item.sizeLabel}", style = MaterialTheme.typography.bodySmall, color = MutedStone)
                                Text(IqdFormatter.format(item.unitPriceIqd * item.qty), color = GoldAccent, fontWeight = FontWeight.Bold)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { onQtyChange(item.variantId, -1) }) { Text("-") }
                                Text("${item.qty}", fontWeight = FontWeight.Bold)
                                TextButton(
                                    onClick = { onQtyChange(item.variantId, 1) },
                                    enabled = item.qty < minOf(item.maxStock, 20)
                                ) { Text("+") }
                            }
                        }
                    }
                }
            }
            Text("مجموع المنتجات: ${IqdFormatter.format(subtotal)}", fontWeight = FontWeight.ExtraBold)
            Button(onClick = onCheckout, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp)) {
                Text("المتابعة لإتمام الطلب")
            }
        }
    }
}

@Composable
private fun CheckoutView(
    state: ShopUiState,
    onBack: () -> Unit,
    onReloadAreas: () -> Unit,
    onCaptchaError: () -> Unit,
    onSubmit: (String, String, String, String?, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var fulfillment by remember { mutableStateOf("delivery") }
    var selectedAreaId by remember(state.deliveryAreas) { mutableStateOf(state.deliveryAreas.firstOrNull()?.id) }
    var addressNote by remember { mutableStateOf("") }
    var turnstileToken by remember { mutableStateOf("") }
    LaunchedEffect(state.turnstileResetNonce) {
        turnstileToken = ""
    }

    val subtotal = state.cart.sumOf { it.unitPriceIqd * it.qty }
    val fee = if (fulfillment == "pickup") 0 else state.deliveryAreas.firstOrNull { it.id == selectedAreaId }?.feeIqd ?: 0
    val captchaReady = !AppConfig.isTurnstileConfigured || turnstileToken.isNotBlank()

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
                Text("إتمام الطلب (نقداً عند الاستلام)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = fulfillment == "delivery", onClick = { fulfillment = "delivery" }, label = { Text("توصيل محلي") })
                FilterChip(selected = fulfillment == "pickup", onClick = { fulfillment = "pickup" }, label = { Text("استلام من حي الوفاء (مجاني)") })
            }
        }
        item {
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("الاسم الكامل") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("رقم الهاتف (07XXXXXXXXX)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (fulfillment == "delivery") {
            item {
                Text("منطقة التوصيل:", fontWeight = FontWeight.Bold)
                if (state.deliveryAreas.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("لا توجد مناطق توصيل محمّلة حالياً.", color = Color(0xFFE11D48), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onReloadAreas) { Text("إعادة تحميل") }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.deliveryAreas, key = { it.id }) { area ->
                            FilterChip(
                                selected = selectedAreaId == area.id,
                                onClick = { selectedAreaId = area.id },
                                label = { Text("${area.nameAr} (${IqdFormatter.format(area.feeIqd)})") }
                            )
                        }
                    }
                }
            }
            item {
                OutlinedTextField(value = addressNote, onValueChange = { addressNote = it }, label = { Text("أقرب نقطة دالة") }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (AppConfig.isTurnstileConfigured) {
            item {
                TurnstileChallengeWidget(
                    siteKey = AppConfig.TURNSTILE_SITE_KEY,
                    resetSignal = state.turnstileResetNonce,
                    onToken = { turnstileToken = it },
                    onError = {
                        turnstileToken = ""
                        onCaptchaError()
                    }
                )
            }
        }
        item {
            Text("الإجمالي النهائي: ${IqdFormatter.format(subtotal + fee)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = GoldAccent)
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { onSubmit(name, phone, fulfillment, selectedAreaId, addressNote, turnstileToken) },
                enabled = !state.isSubmittingOrder && captchaReady && (fulfillment == "pickup" || selectedAreaId != null),
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldOk, contentColor = Color.White)
            ) {
                Text(if (state.isSubmittingOrder) "جاري تأكيد الطلب..." else "تأكيد الطلب الآن")
            }
        }
    }
}

@Composable
private fun OrdersView(state: ShopUiState, onRefresh: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("طلباتي (${state.savedOrders.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (state.savedOrders.isNotEmpty()) {
                    IconButton(onClick = onRefresh, enabled = !state.isRefreshingOrders) {
                        Icon(Icons.Default.Refresh, contentDescription = "تحديث الحالات")
                    }
                }
            }
        }
        if (state.savedOrders.isEmpty()) {
            item { Text("لا توجد طلبات مسجلة بعد.", color = MutedStone) }
        } else {
            items(state.savedOrders, key = { it.orderCode }) { order ->
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("طلب #${order.orderCode}", fontWeight = FontWeight.ExtraBold)
                        Text("الحالة: ${IqdFormatter.statusLabelAr(order.status)}", color = EmeraldOk, fontWeight = FontWeight.Bold)
                        Text("الإجمالي: ${IqdFormatter.format(order.totalIqd)}")
                        OutlinedButton(onClick = {
                            val encodedMsg = IqdFormatter.percentEncodeUrlComponent(
                                order.notificationText.ifBlank { "استفسار عن الطلب #${order.orderCode}" }
                            )
                            openExternalUrl("https://wa.me/${order.branchWhatsapp}?text=$encodedMsg")
                        }) {
                            Text("تواصل مع فرع حي الوفاء عبر واتساب")
                        }
                    }
                }
            }
        }
    }
}
