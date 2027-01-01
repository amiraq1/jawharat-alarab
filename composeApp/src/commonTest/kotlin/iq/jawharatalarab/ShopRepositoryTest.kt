package iq.jawharatalarab

import iq.jawharatalarab.data.DemoCatalog
import iq.jawharatalarab.data.OrderItemPayload
import iq.jawharatalarab.data.PlaceOrderRequest
import iq.jawharatalarab.data.ShopRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ShopRepositoryTest {

    @Test
    fun failsClosedWhenSupabaseUnconfiguredInReleaseOrNonDebugContext() = runTest {
        val repo = ShopRepository(clientProvider = { null })
        val product = DemoCatalog.products.first()
        val variant = product.variants.first { it.stockQty > 0 }
        val req = PlaceOrderRequest(
            requestId = "11111111-1111-1111-1111-111111111111",
            turnstileToken = "",
            branchSlug = "hay-al-wafaa",
            customerName = "أحمد علي",
            customerPhone = "07801234567",
            fulfillment = "pickup",
            deliveryAreaId = null,
            addressNote = "",
            items = listOf(OrderItemPayload(variant.id, 1)),
            expectedTotalIqd = product.basePriceIqd
        )

        val ex = assertFailsWith<IllegalStateException> {
            repo.placeOrder(req)
        }
        assertEquals("STORE_NOT_CONFIGURED", ex.message)
    }

    @Test
    fun allowsDemoOrderOnlyWhenExplicitlyEnabledForDebug() = runTest {
        val repo = ShopRepository(allowDemoOrders = true, clientProvider = { null })
        val product = DemoCatalog.products.first()
        val variant = product.variants.first { it.stockQty > 0 }
        val req = PlaceOrderRequest(
            requestId = "11111111-1111-1111-1111-111111111111",
            turnstileToken = "",
            branchSlug = "hay-al-wafaa",
            customerName = "أحمد علي",
            customerPhone = "07801234567",
            fulfillment = "pickup",
            deliveryAreaId = null,
            addressNote = "",
            items = listOf(OrderItemPayload(variant.id, 1)),
            expectedTotalIqd = product.basePriceIqd
        )

        val res = repo.placeOrder(req)
        assertEquals(product.basePriceIqd, res.totalIqd)
    }
}
