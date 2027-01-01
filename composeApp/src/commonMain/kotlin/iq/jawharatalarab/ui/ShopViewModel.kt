package iq.jawharatalarab.ui

import iq.jawharatalarab.core.config.AppConfig
import iq.jawharatalarab.core.format.IqdFormatter
import iq.jawharatalarab.core.platform.generateRequestId
import iq.jawharatalarab.core.storage.LocalStore
import iq.jawharatalarab.data.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab { HOME, FAVORITES, CART, ORDERS }

data class ShopUiState(
    val isLoading: Boolean = true,
    val isDemoMode: Boolean = !AppConfig.isSupabaseConfigured,
    val activeBranch: BranchDto? = null,
    val activeTab: AppTab = AppTab.HOME,
    val selectedProductId: String? = null,
    val inCheckout: Boolean = false,
    val categories: List<CategoryDto> = emptyList(),
    val selectedCategoryId: String? = null,
    val searchQuery: String = "",
    val products: List<ProductDto> = emptyList(),
    val deliveryAreas: List<DeliveryAreaDto> = emptyList(),
    val cart: List<CartItem> = emptyList(),
    val favorites: Set<String> = emptySet(),
    val savedOrders: List<SavedOrderRef> = emptyList(),
    val isRefreshingOrders: Boolean = false,
    val isSubmittingOrder: Boolean = false,
    val pendingRequestId: String = generateRequestId(),
    val turnstileResetNonce: Int = 0,
    val snackbarMessage: String? = null
)

private data class CartReconcile(
    val cart: List<CartItem>,
    val availabilityChanged: Boolean,
    val priceChanged: Boolean
) {
    val changed: Boolean get() = availabilityChanged || priceChanged

    fun messageAr(includeFee: Boolean): String = when {
        availabilityChanged && (priceChanged || includeFee) ->
            "تغيّر السعر والتوفر في السلة. راجع المجموع الجديد ثم أكّد الطلب من جديد."
        availabilityChanged ->
            "تغيّر التوفر في السلة وحدّثنا الكميات. راجع المجموع ثم أكّد الطلب من جديد."
        else ->
            "تغيّر السعر أو رسوم التوصيل. راجع المجموع الجديد ثم أكّد الطلب من جديد."
    }
}

class ShopViewModel(
    private val repository: ShopDataSource = ShopRepository(),
    private val localStore: LocalStore = LocalStore(),
    dispatcher: CoroutineDispatcher = Dispatchers.Main,
    autoLoad: Boolean = true
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _state: MutableStateFlow<ShopUiState>
    val state: StateFlow<ShopUiState>

    init {
        val mode = if (AppConfig.isSupabaseConfigured) "supabase" else "demo"
        localStore.ensureDataMode(mode)
        _state = MutableStateFlow(
            ShopUiState(
                cart = localStore.loadCart(),
                favorites = localStore.loadFavorites(),
                savedOrders = localStore.loadSavedOrders()
            )
        )
        state = _state.asStateFlow()
        if (autoLoad) loadInitialData()
    }

    fun dispose() {
        scope.cancel()
    }

    /** Rebuilds the saved cart from fresh catalog data (price, name, stock). */
    private fun reconcileCart(cart: List<CartItem>, products: List<ProductDto>): CartReconcile {
        var availabilityChanged = false
        var priceChanged = false
        val updated = cart.mapNotNull { item ->
            val match = products.firstNotNullOfOrNull { p ->
                p.variants.firstOrNull { it.id == item.variantId }?.let { v -> p to v }
            }
            if (match == null || match.second.stockQty <= 0) {
                availabilityChanged = true
                return@mapNotNull null
            }
            val (product, variant) = match
            val freshPrice = variant.priceOverrideIqd ?: product.basePriceIqd
            val freshName = product.nameAr
            val freshMax = variant.stockQty
            val freshQty = item.qty.coerceAtMost(minOf(freshMax, 20))
            if (freshQty != item.qty) availabilityChanged = true
            if (freshPrice != item.unitPriceIqd) priceChanged = true
            item.copy(
                productNameAr = freshName,
                unitPriceIqd = freshPrice,
                maxStock = freshMax,
                qty = freshQty
            )
        }
        // A name change alone does not need a price/stock review, but keep it stored.
        return CartReconcile(updated, availabilityChanged, priceChanged)
    }

    private fun cartSubtotal(cart: List<CartItem>): Int = cart.sumOf { it.unitPriceIqd * it.qty }

    private fun deliveryFee(
        areas: List<DeliveryAreaDto>,
        fulfillment: String,
        areaId: String?
    ): Int {
        if (fulfillment != "delivery") return 0
        return areas.firstOrNull { it.id == areaId }?.feeIqd ?: 0
    }

    fun loadInitialData() {
        scope.launch {
            _state.update { it.copy(isLoading = true) }
            runCatching {
                val branch = repository.loadActiveBranch()
                if (branch == null) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            activeBranch = null,
                            products = emptyList(),
                            deliveryAreas = emptyList(),
                            snackbarMessage = "الفرع غير متاح حالياً"
                        )
                    }
                    return@launch
                }
                // Load the three catalog lists in parallel to cut startup latency.
                val catsJob = async { repository.loadCategories() }
                val prodsJob = async { repository.loadProducts(branch.id) }
                val areasJob = async { repository.loadDeliveryAreas(branch.id) }
                val cats = catsJob.await()
                val prods = prodsJob.await()
                val areas = areasJob.await()
                _state.update { cur ->
                    val reconciled = reconcileCart(cur.cart, prods)
                    if (reconciled.changed) localStore.saveCart(reconciled.cart)
                    cur.copy(
                        isLoading = false,
                        activeBranch = branch,
                        categories = cats,
                        products = prods,
                        deliveryAreas = areas,
                        cart = reconciled.cart,
                        pendingRequestId = if (reconciled.changed) generateRequestId() else cur.pendingRequestId,
                        snackbarMessage = if (reconciled.changed) {
                            reconciled.messageAr(includeFee = false)
                        } else cur.snackbarMessage
                    )
                }
            }.onFailure {
                _state.update {
                    it.copy(
                        isLoading = false,
                        snackbarMessage = "تعذّر تحميل البيانات، تحقق من الاتصال بالإنترنت"
                    )
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _state.update { it.copy(activeTab = tab, selectedProductId = null, inCheckout = false) }
        if (tab == AppTab.ORDERS) {
            refreshSavedOrders()
        }
    }

    fun openProduct(productId: String) {
        _state.update { it.copy(selectedProductId = productId) }
    }

    fun closeProduct() {
        _state.update { it.copy(selectedProductId = null) }
    }

    fun setCategory(categoryId: String?) {
        _state.update { it.copy(selectedCategoryId = categoryId) }
    }

    fun setSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun toggleFavorite(productId: String) {
        _state.update { cur ->
            val updated = if (productId in cur.favorites) cur.favorites - productId else cur.favorites + productId
            localStore.saveFavorites(updated)
            cur.copy(favorites = updated)
        }
    }

    fun addToCart(product: ProductDto, variant: ProductVariantDto, qty: Int = 1) {
        if (variant.stockQty <= 0) {
            _state.update { it.copy(snackbarMessage = "هذا المقاس غير متوفر حالياً") }
            return
        }
        val maxAllowed = minOf(variant.stockQty, 20)
        _state.update { cur ->
            val existing = cur.cart.firstOrNull { it.variantId == variant.id }
            val updated = if (existing != null) {
                cur.cart.map {
                    if (it.variantId == variant.id) {
                        it.copy(maxStock = variant.stockQty, qty = (it.qty + qty).coerceAtMost(maxAllowed))
                    } else it
                }
            } else {
                cur.cart + CartItem(
                    productId = product.id,
                    variantId = variant.id,
                    productNameAr = product.nameAr,
                    colorNameAr = variant.colorNameAr,
                    sizeLabel = variant.sizeLabel,
                    unitPriceIqd = variant.priceOverrideIqd ?: product.basePriceIqd,
                    maxStock = variant.stockQty,
                    imageUrl = variant.imageUrl ?: product.mainImageUrl,
                    qty = qty.coerceAtMost(maxAllowed)
                )
            }
            localStore.saveCart(updated)
            cur.copy(
                cart = updated,
                pendingRequestId = generateRequestId(),
                snackbarMessage = "تمت الإضافة إلى السلة"
            )
        }
    }

    fun updateCartQty(variantId: String, delta: Int) {
        _state.update { cur ->
            val updated = cur.cart.mapNotNull { item ->
                if (item.variantId != variantId) item
                else {
                    val maxAllowed = minOf(item.maxStock, 20)
                    val next = item.qty + delta
                    if (next <= 0) null else item.copy(qty = next.coerceAtMost(maxAllowed))
                }
            }
            localStore.saveCart(updated)
            cur.copy(cart = updated, pendingRequestId = generateRequestId())
        }
    }

    fun refreshSavedOrders() {
        val currentOrders = _state.value.savedOrders
        if (currentOrders.isEmpty() || _state.value.isRefreshingOrders) return
        scope.launch {
            _state.update { it.copy(isRefreshingOrders = true) }
            var hadFailure = false
            val updated = currentOrders.map { order ->
                val result = repository.refreshOrderStatus(order.orderCode, order.trackingToken)
                if (result.isFailure) hadFailure = true
                val freshStatus = result.getOrNull()
                if (freshStatus != null) order.copy(status = freshStatus) else order
            }
            localStore.saveOrders(updated)
            _state.update {
                it.copy(
                    isRefreshingOrders = false,
                    savedOrders = updated,
                    snackbarMessage = if (hadFailure) "تعذّر تحديث بعض الحالات، تحقق من الإنترنت" else it.snackbarMessage
                )
            }
        }
    }

    fun openCheckout() {
        _state.update { it.copy(inCheckout = true, turnstileResetNonce = it.turnstileResetNonce + 1) }
    }

    fun closeCheckout() {
        _state.update { it.copy(inCheckout = false) }
    }

    fun clearSnackbar() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _state.update { it.copy(snackbarMessage = msg) }
    }

    fun submitOrder(
        customerName: String,
        customerPhone: String,
        fulfillment: String,
        deliveryAreaId: String?,
        addressNote: String,
        turnstileToken: String = ""
    ) {
        val cur = _state.value
        if (cur.cart.isEmpty() || cur.isSubmittingOrder) return
        if (customerName.trim().length < 2) {
            _state.update { it.copy(snackbarMessage = "يرجى إدخال الاسم الكامل") }
            return
        }
        if (!IqdFormatter.isValidIraqiPhone(customerPhone)) {
            _state.update { it.copy(snackbarMessage = "أدخل رقم هاتف عراقي صحيح يبدأ بـ 07") }
            return
        }
        if (fulfillment == "delivery" && deliveryAreaId.isNullOrBlank()) {
            _state.update { it.copy(snackbarMessage = "يرجى اختيار منطقة التوصيل") }
            return
        }
        if (fulfillment == "delivery" && addressNote.trim().length < 5) {
            _state.update { it.copy(snackbarMessage = "يرجى كتابة أقرب نقطة دالة للتوصيل") }
            return
        }
        if (AppConfig.isTurnstileConfigured && turnstileToken.isBlank()) {
            _state.update { it.copy(snackbarMessage = "يرجى إكمال التحقق الأمني أولاً") }
            return
        }

        scope.launch {
            _state.update { it.copy(isSubmittingOrder = true) }

            // The server is the price authority. Re-check the catalog and delivery fee
            // before sending, so the customer never confirms a total that is already stale.
            val preflight = runCatching {
                val branch = _state.value.activeBranch ?: repository.loadActiveBranch()
                    ?: throw IllegalStateException("BRANCH_NOT_FOUND")
                val products = repository.loadProducts(branch.id)
                val areas = repository.loadDeliveryAreas(branch.id)
                Triple(branch, products, areas)
            }
            if (preflight.isFailure) {
                _state.update {
                    it.copy(
                        isSubmittingOrder = false,
                        turnstileResetNonce = it.turnstileResetNonce + 1,
                        snackbarMessage = "تعذّر التحقق من الأسعار والمخزون، تحقق من الاتصال وأعد المحاولة"
                    )
                }
                return@launch
            }
            val (branch, freshProducts, freshAreas) = preflight.getOrThrow()
            val latest = _state.value
            val reconciled = reconcileCart(latest.cart, freshProducts)
            val oldFee = deliveryFee(latest.deliveryAreas, fulfillment, deliveryAreaId)
            val newFee = deliveryFee(freshAreas, fulfillment, deliveryAreaId)
            val feeChanged = oldFee != newFee

            if (reconciled.changed || feeChanged) {
                if (reconciled.changed) localStore.saveCart(reconciled.cart)
                _state.update {
                    it.copy(
                        isSubmittingOrder = false,
                        activeBranch = branch,
                        products = freshProducts,
                        deliveryAreas = freshAreas,
                        cart = reconciled.cart,
                        pendingRequestId = if (reconciled.changed) generateRequestId() else it.pendingRequestId,
                        snackbarMessage = reconciled.messageAr(includeFee = feeChanged)
                    )
                }
                return@launch
            }

            val displayedTotal = cartSubtotal(reconciled.cart) + newFee
            val request = PlaceOrderRequest(
                requestId = latest.pendingRequestId,
                turnstileToken = turnstileToken,
                branchSlug = AppConfig.BRANCH_SLUG,
                customerName = customerName.trim(),
                customerPhone = IqdFormatter.normalizeIraqiPhone(customerPhone),
                fulfillment = fulfillment,
                deliveryAreaId = if (fulfillment == "delivery") deliveryAreaId else null,
                addressNote = addressNote.trim(),
                items = reconciled.cart.map { OrderItemPayload(it.variantId, it.qty) }
            )

            _state.update {
                it.copy(activeBranch = branch, products = freshProducts, deliveryAreas = freshAreas)
            }

            runCatching {
                repository.placeOrder(request)
            }.onSuccess { res ->
                val saved = SavedOrderRef(
                    orderCode = res.orderCode,
                    trackingToken = res.trackingToken,
                    totalIqd = res.totalIqd,
                    status = res.status,
                    branchWhatsapp = res.branchWhatsapp,
                    notificationText = res.notificationText
                )
                val updatedOrders = listOf(saved) + _state.value.savedOrders
                localStore.saveOrders(updatedOrders)
                localStore.saveCart(emptyList())
                val totalChanged = res.totalIqd != displayedTotal
                _state.update {
                    it.copy(
                        isSubmittingOrder = false,
                        cart = emptyList(),
                        savedOrders = updatedOrders,
                        inCheckout = false,
                        activeTab = AppTab.ORDERS,
                        pendingRequestId = generateRequestId(),
                        turnstileResetNonce = it.turnstileResetNonce + 1,
                        snackbarMessage = if (totalChanged) {
                            "تم تسجيل الطلب #${res.orderCode} بإجمالي ${IqdFormatter.format(res.totalIqd)}، وهو يختلف عن المعروض. تواصل مع الفرع."
                        } else {
                            "تم تأكيد الطلب #${res.orderCode}"
                        }
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isSubmittingOrder = false,
                        turnstileResetNonce = it.turnstileResetNonce + 1,
                        snackbarMessage = IqdFormatter.errorMessageAr(err.message)
                    )
                }
            }
        }
    }
}
