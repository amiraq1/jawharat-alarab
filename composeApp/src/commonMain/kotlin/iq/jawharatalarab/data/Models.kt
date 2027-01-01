package iq.jawharatalarab.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BranchDto(
    val id: String,
    val slug: String,
    @SerialName("name_ar") val nameAr: String,
    @SerialName("whatsapp_phone") val whatsappPhone: String
)

@Serializable
data class CategoryDto(
    val id: String,
    val slug: String,
    @SerialName("name_ar") val nameAr: String,
    @SerialName("sort_order") val sortOrder: Int = 0
)

@Serializable
data class ProductVariantDto(
    val id: String,
    @SerialName("product_id") val productId: String,
    @SerialName("branch_id") val branchId: String = "",
    @SerialName("color_name_ar") val colorNameAr: String,
    @SerialName("color_hex") val colorHex: String,
    @SerialName("size_label") val sizeLabel: String,
    @SerialName("price_override_iqd") val priceOverrideIqd: Int? = null,
    @SerialName("stock_qty") val stockQty: Int = 0,
    @SerialName("image_url") val imageUrl: String? = null
)

@Serializable
data class ProductDto(
    val id: String,
    @SerialName("category_id") val categoryId: String,
    @SerialName("name_ar") val nameAr: String,
    @SerialName("description_ar") val descriptionAr: String = "",
    @SerialName("base_price_iqd") val basePriceIqd: Int,
    @SerialName("compare_at_price_iqd") val compareAtPriceIqd: Int? = null,
    @SerialName("badge_ar") val badgeAr: String? = null,
    @SerialName("main_image_url") val mainImageUrl: String = "",
    @SerialName("product_variants") val variants: List<ProductVariantDto> = emptyList()
)

@Serializable
data class DeliveryAreaDto(
    val id: String,
    @SerialName("branch_id") val branchId: String = "",
    @SerialName("name_ar") val nameAr: String,
    @SerialName("fee_iqd") val feeIqd: Int,
    @SerialName("sort_order") val sortOrder: Int = 0
)

@Serializable
data class CartItem(
    val productId: String,
    val variantId: String,
    val productNameAr: String,
    val colorNameAr: String,
    val sizeLabel: String,
    val unitPriceIqd: Int,
    val maxStock: Int = 20,
    val imageUrl: String,
    val qty: Int
)

@Serializable
data class OrderItemPayload(
    @SerialName("variant_id") val variantId: String,
    val qty: Int
)

@Serializable
data class PlaceOrderRequest(
    @SerialName("request_id") val requestId: String,
    @SerialName("turnstile_token") val turnstileToken: String,
    @SerialName("branch_slug") val branchSlug: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("customer_phone") val customerPhone: String,
    val fulfillment: String,
    @SerialName("delivery_area_id") val deliveryAreaId: String?,
    @SerialName("address_note") val addressNote: String,
    val items: List<OrderItemPayload>,
    @SerialName("expected_total_iqd") val expectedTotalIqd: Int? = null
)

@Serializable
data class PlaceOrderResponse(
    @SerialName("order_id") val orderId: String,
    @SerialName("request_id") val requestId: String,
    @SerialName("order_code") val orderCode: String,
    @SerialName("tracking_token") val trackingToken: String,
    val status: String,
    @SerialName("subtotal_iqd") val subtotalIqd: Int,
    @SerialName("delivery_fee_iqd") val deliveryFeeIqd: Int,
    @SerialName("total_iqd") val totalIqd: Int,
    @SerialName("branch_whatsapp") val branchWhatsapp: String,
    @SerialName("already_notified") val alreadyNotified: Boolean = false,
    @SerialName("notification_text") val notificationText: String? = null
)

@Serializable
data class SavedOrderRef(
    val orderCode: String,
    val trackingToken: String,
    val totalIqd: Int,
    val status: String,
    val branchWhatsapp: String,
    val notificationText: String
)
