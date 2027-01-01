package iq.jawharatalarab

import com.russhwolf.settings.MapSettings
import iq.jawharatalarab.core.storage.LocalStore
import iq.jawharatalarab.data.*
import iq.jawharatalarab.ui.AppTab
import iq.jawharatalarab.ui.ShopViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ShopViewModelTest {

    private class FakeDataSource(
        private val failPlaceOrder: Boolean = false,
        var products: List<ProductDto> = DemoCatalog.products,
        var deliveryAreas: List<DeliveryAreaDto> = DemoCatalog.deliveryAreas,
        private val failCatalog: Boolean = false,
        private val responseTotalIqd: Int = 67000
    ) : ShopDataSource {
        val placeOrderRequests = mutableListOf<PlaceOrderRequest>()

        override suspend fun loadActiveBranch() = DemoCatalog.branch
        override suspend fun loadCategories() = DemoCatalog.categories
        override suspend fun loadProducts(branchId: String?): List<ProductDto> {
            if (failCatalog) throw IllegalStateException("offline")
            return if (branchId.isNullOrBlank()) emptyList() else products
        }
        override suspend fun loadDeliveryAreas(branchId: String?): List<DeliveryAreaDto> {
            if (failCatalog) throw IllegalStateException("offline")
            return if (branchId.isNullOrBlank()) emptyList() else deliveryAreas
        }
        override suspend fun placeOrder(request: PlaceOrderRequest): PlaceOrderResponse {
            placeOrderRequests.add(request)
            if (failPlaceOrder) throw IllegalStateException("Network timeout")
            return PlaceOrderResponse(
                orderId = request.requestId,
                requestId = request.requestId,
                orderCode = "JA-1001",
                trackingToken = "tok-1",
                status = "pending",
                subtotalIqd = 65000,
                deliveryFeeIqd = 2000,
                totalIqd = responseTotalIqd,
                branchWhatsapp = "9647800000000",
                notificationText = "طلب #JA-1001"
            )
        }
        override suspend fun refreshOrderStatus(orderCode: String, trackingToken: String) = Result.success("confirmed")
    }

    private fun productWithChangedVariantPrice(extra: Int): List<ProductDto> =
        DemoCatalog.products.map { p ->
            if (p.id == DemoCatalog.products.first().id) p.copy(basePriceIqd = p.basePriceIqd + extra) else p
        }

    @Test
    fun capsCartQuantityAtVariantStockOnAddAndIncrement() {
        val store = LocalStore(MapSettings())
        val vm = ShopViewModel(FakeDataSource(), store, StandardTestDispatcher(), autoLoad = false)
        val product = DemoCatalog.products.first()
        val lowStockVariant = product.variants.first { it.stockQty == 3 }

        vm.addToCart(product, lowStockVariant, qty = 10)
        assertEquals(3, vm.state.value.cart.single().qty)
        vm.updateCartQty(lowStockVariant.id, 1)
        assertEquals(3, vm.state.value.cart.single().qty)
        vm.dispose()
    }

    @Test
    fun submitsOrderAndRefreshesStatus() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val vm = ShopViewModel(FakeDataSource(), store, dispatcher, autoLoad = false)
        val product = DemoCatalog.products.first()
        vm.addToCart(product, product.variants.first { it.stockQty > 0 }, qty = 1)

        vm.submitOrder("أحمد علي", "٠٧٨٠١٢٣٤٥٦٧", "pickup", null, "")
        advanceUntilIdle()

        assertTrue(vm.state.value.cart.isEmpty())
        assertEquals(AppTab.ORDERS, vm.state.value.activeTab)
        assertEquals("JA-1001", vm.state.value.savedOrders.single().orderCode)

        vm.refreshSavedOrders()
        advanceUntilIdle()
        assertEquals("confirmed", vm.state.value.savedOrders.single().status)
        vm.dispose()
    }

    @Test
    fun resetsTurnstileNonceOnNetworkFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val vm = ShopViewModel(FakeDataSource(failPlaceOrder = true), store, dispatcher, autoLoad = false)
        val product = DemoCatalog.products.first()
        vm.addToCart(product, product.variants.first { it.stockQty > 0 }, qty = 1)
        val beforeNonce = vm.state.value.turnstileResetNonce

        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "spent-token")
        advanceUntilIdle()

        assertFalse(vm.state.value.isSubmittingOrder)
        assertEquals(beforeNonce + 1, vm.state.value.turnstileResetNonce)
        assertEquals(1, vm.state.value.cart.size)
        vm.dispose()
    }

    @Test
    fun requiresSecondConfirmationWhenPriceChanged() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val repo = FakeDataSource(products = productWithChangedVariantPrice(5000))
        val vm = ShopViewModel(repo, store, dispatcher, autoLoad = false)
        val product = DemoCatalog.products.first()
        val variant = product.variants.first { it.stockQty > 0 }
        vm.addToCart(product, variant, qty = 1)
        val beforeId = vm.state.value.pendingRequestId

        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "tok")
        advanceUntilIdle()

        assertTrue(repo.placeOrderRequests.isEmpty())
        assertFalse(vm.state.value.isSubmittingOrder)
        assertEquals(product.basePriceIqd + 5000, vm.state.value.cart.single().unitPriceIqd)
        assertNotEquals(beforeId, vm.state.value.pendingRequestId)
        assertNotNull(vm.state.value.snackbarMessage)
        assertTrue(vm.state.value.snackbarMessage!!.contains("راجع المجموع"))

        // Second confirmation uses the fresh price and succeeds.
        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "tok2")
        advanceUntilIdle()
        assertEquals(1, repo.placeOrderRequests.size)
        assertTrue(vm.state.value.cart.isEmpty())
        vm.dispose()
    }

    @Test
    fun dropsOutOfStockItemAndDoesNotSubmit() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val product = DemoCatalog.products.first()
        val variant = product.variants.first { it.stockQty > 0 }
        val soldOut = DemoCatalog.products.map { p ->
            if (p.id == product.id) p.copy(variants = p.variants.map { v ->
                if (v.id == variant.id) v.copy(stockQty = 0) else v
            }) else p
        }
        val repo = FakeDataSource(products = soldOut)
        val vm = ShopViewModel(repo, store, dispatcher, autoLoad = false)
        vm.addToCart(product, variant, qty = 1)

        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "tok")
        advanceUntilIdle()

        assertTrue(repo.placeOrderRequests.isEmpty())
        assertTrue(vm.state.value.cart.isEmpty())
        assertTrue(vm.state.value.snackbarMessage!!.contains("التوفر"))
        vm.dispose()
    }

    @Test
    fun requiresSecondConfirmationWhenDeliveryFeeChanged() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val area = DemoCatalog.deliveryAreas.first()
        val repo = FakeDataSource(
            deliveryAreas = DemoCatalog.deliveryAreas.map {
                if (it.id == area.id) it.copy(feeIqd = area.feeIqd + 1500) else it
            }
        )
        val vm = ShopViewModel(repo, store, dispatcher, autoLoad = false)
        val product = DemoCatalog.products.first()
        vm.addToCart(product, product.variants.first { it.stockQty > 0 }, qty = 1)

        vm.submitOrder("أحمد علي", "07801234567", "delivery", area.id, "قرب الجامع", turnstileToken = "tok")
        advanceUntilIdle()

        assertTrue(repo.placeOrderRequests.isEmpty())
        assertEquals(area.feeIqd + 1500, vm.state.value.deliveryAreas.first { it.id == area.id }.feeIqd)
        assertTrue(vm.state.value.snackbarMessage!!.contains("رسوم التوصيل"))
        vm.dispose()
    }

    @Test
    fun blocksSubmitWhenPriceCheckFails() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val repo = FakeDataSource(failCatalog = true)
        val vm = ShopViewModel(repo, store, dispatcher, autoLoad = false)
        val product = DemoCatalog.products.first()
        vm.addToCart(product, product.variants.first { it.stockQty > 0 }, qty = 1)

        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "tok")
        advanceUntilIdle()

        assertTrue(repo.placeOrderRequests.isEmpty())
        assertFalse(vm.state.value.isSubmittingOrder)
        assertEquals(1, vm.state.value.cart.size)
        assertTrue(vm.state.value.snackbarMessage!!.contains("الأسعار"))
        vm.dispose()
    }

    @Test
    fun showsNoticeWhenServerTotalDiffersFromDisplayed() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val repo = FakeDataSource(responseTotalIqd = 69999)
        val vm = ShopViewModel(repo, store, dispatcher, autoLoad = false)
        val product = DemoCatalog.products.first()
        vm.addToCart(product, product.variants.first { it.stockQty > 0 }, qty = 1)

        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "tok")
        advanceUntilIdle()

        assertEquals(1, repo.placeOrderRequests.size)
        assertTrue(vm.state.value.snackbarMessage!!.contains("يختلف عن المعروض"))
        vm.dispose()
    }

    @Test
    fun clearsDemoCartAndOrdersWhenModeChanges() {
        val store = LocalStore(MapSettings())
        store.ensureDataMode("demo")
        store.saveOrders(listOf(SavedOrderRef("JA-DEMO-1", "t", 1000, "pending", "9647800000000", "txt")))
        store.ensureDataMode("supabase")
        assertTrue(store.loadSavedOrders().isEmpty())
        assertTrue(store.loadCart().isEmpty())
    }

    @Test
    fun incrementsTurnstileNonceWhenOpeningCheckout() {
        val store = LocalStore(MapSettings())
        val vm = ShopViewModel(FakeDataSource(), store, StandardTestDispatcher(), autoLoad = false)
        val before = vm.state.value.turnstileResetNonce
        vm.openCheckout()
        assertTrue(vm.state.value.inCheckout)
        assertEquals(before + 1, vm.state.value.turnstileResetNonce)
        vm.dispose()
    }
}
