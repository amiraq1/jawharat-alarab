package iq.jawharatalarab

import iq.jawharatalarab.core.format.displayPricing
import iq.jawharatalarab.core.format.formatCardPrice
import iq.jawharatalarab.core.format.sortProductsByPrice
import iq.jawharatalarab.data.ProductDto
import iq.jawharatalarab.data.ProductVariantDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProductPricingTest {

    private fun variant(id: String, priceOverride: Int?, stock: Int) = ProductVariantDto(
        id = id,
        productId = "p",
        branchId = "b",
        colorNameAr = "أسود",
        colorHex = "#000000",
        sizeLabel = id,
        priceOverrideIqd = priceOverride,
        stockQty = stock
    )

    private fun product(id: String, basePrice: Int, variants: List<ProductVariantDto>) = ProductDto(
        id = id,
        categoryId = "cat",
        nameAr = "منتج $id",
        basePriceIqd = basePrice,
        variants = variants
    )

    @Test
    fun usesLowerOverridePriceWhenAvailable() {
        val p = product("low", 50000, listOf(variant("v1", 42000, 3), variant("v2", null, 2)))
        val pricing = p.displayPricing()
        assertEquals(42000, pricing.minPriceIqd)
        assertTrue(pricing.hasPriceRange)
        assertFalse(pricing.isOutOfStock)
        assertTrue(formatCardPrice(pricing).startsWith("ابتداءً من"))
    }

    @Test
    fun usesHigherOverridePriceWhenAllAvailableVariantsOverride() {
        val p = product("high", 50000, listOf(variant("v1", 60000, 2), variant("v2", 70000, 1)))
        val pricing = p.displayPricing()
        assertEquals(60000, pricing.minPriceIqd)
        assertTrue(pricing.hasPriceRange)
        assertTrue(formatCardPrice(pricing).contains("60,000"))
    }

    @Test
    fun outOfStockCheaperVariantDoesNotLowerDisplayedPrice() {
        val p = product("oos-cheap", 50000, listOf(variant("v1", 30000, 0), variant("v2", 55000, 4)))
        val pricing = p.displayPricing()
        assertEquals(55000, pricing.minPriceIqd)
        assertFalse(pricing.hasPriceRange)
        assertFalse(pricing.isOutOfStock)
        assertEquals("55,000 د.ع", formatCardPrice(pricing))
    }

    @Test
    fun variantWithoutOverrideUsesBasePrice() {
        val p = product("base", 48000, listOf(variant("v1", null, 5)))
        val pricing = p.displayPricing()
        assertEquals(48000, pricing.minPriceIqd)
        assertFalse(pricing.hasPriceRange)
        assertEquals("48,000 د.ع", formatCardPrice(pricing))
    }

    @Test
    fun outOfStockProductSortsAfterAvailableProductsInBothDirections() {
        val pOos = product("oos", 10000, listOf(variant("v1", 10000, 0)))
        val pMid = product("mid", 50000, listOf(variant("v2", null, 2)))
        val pLow = product("low", 50000, listOf(variant("v3", 35000, 2)))

        assertTrue(pOos.displayPricing().isOutOfStock)
        val asc = sortProductsByPrice(listOf(pOos, pMid, pLow), ascending = true).map { it.id }
        val desc = sortProductsByPrice(listOf(pOos, pMid, pLow), ascending = false).map { it.id }

        assertEquals(listOf("low", "mid", "oos"), asc)
        assertEquals(listOf("mid", "low", "oos"), desc)
    }
}
