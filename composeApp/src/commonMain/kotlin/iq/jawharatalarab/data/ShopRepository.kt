package iq.jawharatalarab.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.call.body
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import iq.jawharatalarab.core.config.AppConfig
import iq.jawharatalarab.core.network.SupabaseFactory
import iq.jawharatalarab.core.platform.isReleaseBuild
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

interface ShopDataSource {
    suspend fun loadActiveBranch(): BranchDto?
    suspend fun loadCategories(): List<CategoryDto>
    suspend fun loadProducts(branchId: String?): List<ProductDto>
    suspend fun loadDeliveryAreas(branchId: String?): List<DeliveryAreaDto>
    suspend fun placeOrder(request: PlaceOrderRequest): PlaceOrderResponse
    suspend fun refreshOrderStatus(orderCode: String, trackingToken: String): Result<String?>
}

class ShopRepository(
    private val allowDemoOrders: Boolean = !isReleaseBuild(),
    private val clientProvider: () -> SupabaseClient? = { SupabaseFactory.client }
) : ShopDataSource {
    private val client get() = clientProvider()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun loadActiveBranch(): BranchDto? {
        val sb = client ?: return DemoCatalog.branch
        return sb.from("branches")
            .select {
                filter {
                    eq("slug", AppConfig.BRANCH_SLUG)
                    eq("is_active", true)
                }
            }
            .decodeList<BranchDto>()
            .firstOrNull()
    }

    override suspend fun loadCategories(): List<CategoryDto> {
        val sb = client ?: return DemoCatalog.categories
        return sb.from("categories")
            .select {
                filter { eq("is_active", true) }
                order("sort_order", Order.ASCENDING)
            }
            .decodeList()
    }

    override suspend fun loadProducts(branchId: String?): List<ProductDto> {
        if (branchId.isNullOrBlank()) return emptyList()
        val sb = client ?: return DemoCatalog.products
        val products = sb.from("products")
            .select(Columns.raw("*, product_variants!inner(*)")) {
                filter {
                    eq("is_active", true)
                    eq("product_variants.branch_id", branchId)
                    eq("product_variants.is_active", true)
                }
            }
            .decodeList<ProductDto>()

        return products.map { p ->
            p.copy(variants = p.variants.filter { it.branchId == branchId })
        }.filter { it.variants.isNotEmpty() }
    }

    override suspend fun loadDeliveryAreas(branchId: String?): List<DeliveryAreaDto> {
        if (branchId.isNullOrBlank()) return emptyList()
        val sb = client ?: return DemoCatalog.deliveryAreas
        return sb.from("delivery_areas")
            .select {
                filter {
                    eq("is_active", true)
                    eq("branch_id", branchId)
                }
                order("sort_order", Order.ASCENDING)
            }
            .decodeList()
    }

    override suspend fun placeOrder(request: PlaceOrderRequest): PlaceOrderResponse {
        val sb = client
        if (sb == null) {
            if (!allowDemoOrders) {
                throw IllegalStateException("STORE_NOT_CONFIGURED")
            }
            val subtotal = request.items.sumOf { item ->
                val product = DemoCatalog.products.firstOrNull { p -> p.variants.any { it.id == item.variantId } }
                val variant = product?.variants?.firstOrNull { it.id == item.variantId }
                val unitPrice = variant?.priceOverrideIqd ?: product?.basePriceIqd ?: 45000
                unitPrice * item.qty
            }
            val fee = if (request.fulfillment == "pickup") 0 else {
                DemoCatalog.deliveryAreas.firstOrNull { it.id == request.deliveryAreaId }?.feeIqd ?: 2000
            }
            val code = "JA-DEMO-${(100..999).random()}"
            val total = subtotal + fee
            return PlaceOrderResponse(
                orderId = request.requestId,
                requestId = request.requestId,
                orderCode = code,
                trackingToken = request.requestId,
                status = "pending",
                subtotalIqd = subtotal,
                deliveryFeeIqd = fee,
                totalIqd = total,
                branchWhatsapp = DemoCatalog.branch.whatsappPhone,
                notificationText = "طلب تجريبي #$code — الزبون: ${request.customerName} — الإجمالي: $total د.ع"
            )
        }

        val response = sb.functions.invoke(
            function = "place-order",
            body = request
        )
        if (!response.status.isSuccess()) {
            val raw = runCatching { response.bodyAsText() }.getOrDefault("")
            val errObj = runCatching { json.decodeFromString<JsonObject>(raw) }.getOrNull()
            val errCode = errObj?.get("error")?.jsonPrimitive?.content ?: "ORDER_REJECTED"
            val formatted = when (errCode) {
                "PRICE_CHANGED" -> {
                    val actual = errObj?.get("actual_total_iqd")?.jsonPrimitive?.content
                    if (actual != null) "PRICE_CHANGED:$actual" else errCode
                }
                "REQUEST_ID_CONFLICT" -> {
                    val existingCode = errObj?.get("existing_order_code")?.jsonPrimitive?.content
                    if (existingCode != null) "REQUEST_ID_CONFLICT:$existingCode" else errCode
                }
                else -> errCode
            }
            throw IllegalStateException(formatted)
        }
        return response.body()
    }

    override suspend fun refreshOrderStatus(orderCode: String, trackingToken: String): Result<String?> {
        val sb = client ?: return Result.success(null)
        return runCatching {
            val raw = sb.postgrest.rpc(
                function = "get_order_by_token",
                parameters = buildJsonObject {
                    put("p_order_code", orderCode)
                    put("p_tracking_token", trackingToken)
                }
            ).decodeAs<JsonElement>()
            (raw as? JsonObject)?.get("status")?.jsonPrimitive?.content
        }
    }
}

object DemoCatalog {
    val branch = BranchDto(
        id = "branch-wafaa-demo",
        slug = "hay-al-wafaa",
        nameAr = "فرع حي الوفاء",
        whatsappPhone = "9647800000000"
    )

    val categories = listOf(
        CategoryDto("cat-men", "men", "رجالي", 1),
        CategoryDto("cat-women", "women", "نسائي", 2),
        CategoryDto("cat-kids", "youth-kids", "شبابي وأطفال", 3)
    )

    val deliveryAreas = listOf(
        DeliveryAreaDto("area-wafaa", branch.id, "حي الوفاء (توصيل سريع)", 2000, 1),
        DeliveryAreaDto("area-milad", branch.id, "حي الميلاد / حي السلام / الجمعية", 3000, 2),
        DeliveryAreaDto("area-najaf", branch.id, "مركز النجف / حي الأمير / الغدير", 3000, 3),
        DeliveryAreaDto("area-kufa", branch.id, "الكوفة وضواحيها", 4000, 4)
    )

    val products = listOf(
        ProductDto(
            id = "p1",
            categoryId = "cat-men",
            nameAr = "جاكيت بليزر كاجوال كلاسيك",
            descriptionAr = "بليزر رجالي بخامة كتان مريحة متوفر في فرع حي الوفاء.",
            basePriceIqd = 65000,
            compareAtPriceIqd = 78000,
            badgeAr = "خصم 17%",
            variants = listOf(
                ProductVariantDto("v1", "p1", branch.id, "كحلي داكن", "#1E293B", "L", stockQty = 8),
                ProductVariantDto("v2", "p1", branch.id, "كحلي داكن", "#1E293B", "XL", stockQty = 3),
                ProductVariantDto("v3", "p1", branch.id, "كحلي داكن", "#1E293B", "XXL", stockQty = 0)
            )
        ),
        ProductDto(
            id = "p2",
            categoryId = "cat-women",
            nameAr = "فستان بليسيه محتشم بحزام ذهبي",
            descriptionAr = "فستان طويل بكسرات ناعمة وحزام خصر ذهبي رفيع.",
            basePriceIqd = 54000,
            compareAtPriceIqd = 65000,
            badgeAr = "الأكثر طلباً",
            variants = listOf(
                ProductVariantDto("v4", "p2", branch.id, "أخضر مريمي", "#8FA392", "M", stockQty = 6),
                ProductVariantDto("v5", "p2", branch.id, "أخضر مريمي", "#8FA392", "L", stockQty = 4)
            )
        ),
        ProductDto(
            id = "p3",
            categoryId = "cat-kids",
            nameAr = "طقم هودي محبوك مع جينز كاجوال",
            descriptionAr = "طقم عملي دافئ للاستخدام اليومي.",
            basePriceIqd = 49000,
            compareAtPriceIqd = 58000,
            badgeAr = "طقم متكامل",
            variants = listOf(
                ProductVariantDto("v6", "p3", branch.id, "بيج / جينز", "#CFC1AD", "10-12 سنة", stockQty = 5),
                ProductVariantDto("v7", "p3", branch.id, "بيج / جينز", "#CFC1AD", "S", stockQty = 3)
            )
        )
    )
}
