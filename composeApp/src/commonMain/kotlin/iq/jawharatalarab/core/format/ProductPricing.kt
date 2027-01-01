package iq.jawharatalarab.core.format

import iq.jawharatalarab.data.ProductDto

data class ProductDisplayPricing(
    val minPriceIqd: Int,
    val hasPriceRange: Boolean,
    val isOutOfStock: Boolean
)

fun ProductDto.displayPricing(): ProductDisplayPricing {
    val available = variants.filter { it.stockQty > 0 }
    if (available.isNotEmpty()) {
        val prices = available.map { it.priceOverrideIqd ?: basePriceIqd }
        return ProductDisplayPricing(
            minPriceIqd = prices.min(),
            hasPriceRange = prices.distinct().size > 1,
            isOutOfStock = false
        )
    }
    val allPrices = variants.map { it.priceOverrideIqd ?: basePriceIqd }
    return ProductDisplayPricing(
        minPriceIqd = allPrices.minOrNull() ?: basePriceIqd,
        hasPriceRange = false,
        isOutOfStock = true
    )
}

fun formatCardPrice(pricing: ProductDisplayPricing): String =
    if (pricing.hasPriceRange) {
        "ابتداءً من ${IqdFormatter.format(pricing.minPriceIqd)}"
    } else {
        IqdFormatter.format(pricing.minPriceIqd)
    }

fun sortProductsByPrice(products: List<ProductDto>, ascending: Boolean): List<ProductDto> =
    products.sortedWith { a, b ->
        val pa = a.displayPricing()
        val pb = b.displayPricing()
        when {
            pa.isOutOfStock != pb.isOutOfStock -> if (pa.isOutOfStock) 1 else -1
            ascending -> pa.minPriceIqd.compareTo(pb.minPriceIqd)
            else -> pb.minPriceIqd.compareTo(pa.minPriceIqd)
        }
    }
