package iq.jawharatalarab

import iq.jawharatalarab.core.format.IqdFormatter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IqdFormatterTest {
    @Test
    fun formatsIqdWithCommas() {
        assertEquals("65,000 د.ع", IqdFormatter.format(65000))
        assertEquals("2,000 د.ع", IqdFormatter.format(2000))
    }

    @Test
    fun normalizesArabicDigitsAndCountryCode() {
        assertEquals("07801234567", IqdFormatter.normalizeIraqiPhone("٠٧٨٠١٢٣٤٥٦٧"))
        assertEquals("07801234567", IqdFormatter.normalizeIraqiPhone("+964 780-123-4567"))
        assertTrue(IqdFormatter.isValidIraqiPhone("٠٧٧١٢٣٤٥٦٧٨"))
        assertFalse(IqdFormatter.isValidIraqiPhone("12345678"))
    }

    @Test
    fun percentEncodesHashAndArabicText() {
        val encoded = IqdFormatter.percentEncodeUrlComponent("طلب #JA-1001")
        assertFalse(encoded.contains("#"))
        assertFalse(encoded.contains(" "))
        assertTrue(encoded.contains("%23"))
    }

    @Test
    fun translatesStatusesAndErrorsToArabic() {
        assertEquals("قيد المراجعة", IqdFormatter.statusLabelAr("pending"))
        assertEquals("ملغى", IqdFormatter.statusLabelAr("cancelled"))
        assertTrue(IqdFormatter.errorMessageAr("OUT_OF_STOCK").contains("المخزون"))
    }

    @Test
    fun translatesServerErrorCodesToArabic() {
        assertTrue(IqdFormatter.errorMessageAr("INVALID_CUSTOMER_NAME").contains("الاسم"))
        assertTrue(IqdFormatter.errorMessageAr("CART_EMPTY").contains("السلة"))
        assertTrue(IqdFormatter.errorMessageAr("BRANCH_NOT_FOUND").contains("الفرع"))
        assertTrue(IqdFormatter.errorMessageAr("INVALID_ITEMS").contains("بيانات الطلب"))
    }
}
