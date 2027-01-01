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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ShopViewModelTest {

    private class FakeDataSource(
        private val failPlaceOrder: Boolean = false
    ) : ShopDataSource {
        var placeOrderCalls = 0
            private set

        override suspend fun loadActiveBranch() = DemoCatalog.branch
        override suspend fun loadCategories() = DemoCatalog.categories
        override suspend fun loadProducts(branchId: String?) = if (branchId.isNullOrBlank()) emptyList() else DemoCatalog.products
        override suspend fun loadDeliveryAreas(branchId: String?) = if (branchId.isNullOrBlank()) emptyList() else DemoCatalog.deliveryAreas
        override suspend fun placeOrder(request: PlaceOrderRequest): PlaceOrderResponse {
            placeOrderCalls++
            if (failPlaceOrder) throw IllegalStateException("Network timeout")
            return PlaceOrderResponse(
                orderId = request.requestId,
                requestId = request.requestId,
                orderCode = "JA-1001",
                trackingToken = "tok-1",
                status = "pending",
                subtotalIqd = 65000,
                deliveryFeeIqd = 2000,
                totalIqd = 67000,
                branchWhatsapp = "9647800000000",
                notificationText = "طلب #JA-1001"
            )
        }
        override suspend fun refreshOrderStatus(orderCode: String, trackingToken: String) = Result.success("confirmed")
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
        val vm = ShopViewModel(FakeDataSource(), store, dispatcher, autoLoad = false, requireTurnstile = false)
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
    fun blocksOrderSubmissionWhenTurnstileRequiredAndTokenMissing() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val repo = FakeDataSource()
        val vm = ShopViewModel(repo, store, dispatcher, autoLoad = false, requireTurnstile = true)
        val product = DemoCatalog.products.first()
        vm.addToCart(product, product.variants.first { it.stockQty > 0 }, qty = 1)

        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "")
        advanceUntilIdle()

        assertEquals(0, repo.placeOrderCalls)
        assertEquals(1, vm.state.value.cart.size)
        assertFalse(vm.state.value.isSubmittingOrder)
        assertEquals("يرجى إكمال التحقق الأمني أولاً", vm.state.value.snackbarMessage)
        vm.dispose()
    }

    @Test
    fun allowsOrderSubmissionWhenTurnstileRequiredAndTokenProvided() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val store = LocalStore(MapSettings())
        val repo = FakeDataSource()
        val vm = ShopViewModel(repo, store, dispatcher, autoLoad = false, requireTurnstile = true)
        val product = DemoCatalog.products.first()
        vm.addToCart(product, product.variants.first { it.stockQty > 0 }, qty = 1)

        vm.submitOrder("أحمد علي", "07801234567", "pickup", null, "", turnstileToken = "valid-test-token")
        advanceUntilIdle()

        assertEquals(1, repo.placeOrderCalls)
        assertTrue(vm.state.value.cart.isEmpty())
        assertEquals(AppTab.ORDERS, vm.state.value.activeTab)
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
