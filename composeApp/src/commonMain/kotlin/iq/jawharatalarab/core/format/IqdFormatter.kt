package iq.jawharatalarab.core.format

object IqdFormatter {
    fun format(amountIqd: Int): String {
        val raw = amountIqd.toString()
        val sb = StringBuilder()
        var count = 0
        for (i in raw.length - 1 downTo 0) {
            if (count > 0 && count % 3 == 0 && raw[i] != '-') {
                sb.append(',')
            }
            sb.append(raw[i])
            count++
        }
        return "${sb.reverse()} د.ع"
    }

    fun normalizeIraqiPhone(input: String): String {
        val mapped = input.map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
                in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
                else -> ch
            }
        }.filter { it.isDigit() }.joinToString("")

        return when {
            mapped.startsWith("009647") && mapped.length == 15 -> "0" + mapped.drop(5)
            mapped.startsWith("9647") && mapped.length == 13 -> "0" + mapped.drop(3)
            else -> mapped
        }
    }

    fun isValidIraqiPhone(input: String): Boolean {
        val normalized = normalizeIraqiPhone(input)
        return normalized.length == 11 && normalized.startsWith("07") && normalized.all { it.isDigit() }
    }

    fun statusLabelAr(status: String): String = when (status) {
        "pending" -> "قيد المراجعة"
        "confirmed" -> "تم تأكيد الطلب"
        "preparing" -> "قيد التجهيز في فرع حي الوفاء"
        "out_for_delivery" -> "مع مندوب التوصيل"
        "ready_for_pickup" -> "جاهز للاستلام من الفرع"
        "delivered" -> "تم التسليم"
        "cancelled" -> "ملغى"
        else -> status
    }

    fun errorMessageAr(codeOrRaw: String?): String {
        val code = codeOrRaw.orEmpty()
        return when {
            code.contains("PRICE_CHANGED") -> "تغيّر السعر أو رسوم التوصيل. راجع المجموع الجديد ثم أكّد الطلب من جديد."
            code.startsWith("REQUEST_ID_CONFLICT:") -> {
                val existingCode = code.removePrefix("REQUEST_ID_CONFLICT:").trim()
                "تم تسجيل طلبك السابق #$existingCode قبل التعديل. اضغط تأكيد مجدداً لإنشاء طلب جديد بالتعديلات الحالية."
            }
            code.contains("REQUEST_ID_CONFLICT") -> "تم تسجيل طلبك السابق قبل التعديل. اضغط تأكيد مجدداً لإنشاء طلب جديد."
            code.contains("STORE_NOT_CONFIGURED") -> "التطبيق غير مهيأ للاتصال بالمتجر، يرجى تحديث التطبيق"
            code.contains("OUT_OF_STOCK") -> "عذراً، الكمية المطلوبة غير متوفرة حالياً في المخزون"
            code.contains("INVALID_PHONE") -> "يرجى إدخال رقم هاتف عراقي صحيح يبدأ بـ 07"
            code.contains("ADDRESS_REQUIRED") -> "يرجى كتابة أقرب نقطة دالة للتوصيل"
            code.contains("VARIANT_NOT_FOUND") -> "أحد المقاسات المختارة لم يعد متوفراً في هذا الفرع"
            code.contains("INVALID_DELIVERY_AREA") -> "يرجى اختيار منطقة توصيل صالحة"
            code.contains("MAX_QTY_EXCEEDED") -> "تجاوزت الحد الأقصى المسموح به للكمية في الطلب الواحد"
            code.contains("CAPTCHA_REQUIRED") || code.contains("CAPTCHA_FAILED") -> "يرجى إكمال التحقق الأمني قبل تأكيد الطلب"
            code.contains("CAPTCHA_MISCONFIGURED") -> "خدمة التحقق الأمني غير مهيأة حالياً، يرجى التواصل مع الفرع"
            code.contains("RATE_LIMITED") -> "أرسلت طلبات كثيرة خلال دقيقة، انتظر قليلاً ثم حاول مجدداً"
            code.contains("INVALID_CUSTOMER_NAME") -> "يرجى إدخال الاسم الكامل بشكل صحيح"
            code.contains("CART_EMPTY") -> "السلة فارغة، أضف منتجاً واحداً على الأقل"
            code.contains("BRANCH_NOT_FOUND") -> "الفرع غير متاح حالياً لاستقبال الطلبات"
            code.contains("REQUEST_ID_REQUIRED") || code.contains("INVALID_REQUEST_ID") ||
                code.contains("INVALID_ITEM_PAYLOAD") || code.contains("INVALID_ITEMS") ||
                code.contains("INVALID_ITEM_ENTRY") || code.contains("INVALID_FULFILLMENT") ||
                code.contains("INVALID_CUSTOMER_FIELDS") -> "بيانات الطلب غير صالحة، راجع الحقول وأعد المحاولة"
            code.contains("ORDER_REJECTED") -> "تعذّر قبول الطلب، راجع بياناتك وحاول مجدداً"
            else -> "تعذّر إتمام الطلب حالياً، تحقق من الإنترنت وحاول مجدداً"
        }
    }

    fun percentEncodeUrlComponent(input: String): String {
        val hex = "0123456789ABCDEF"
        val bytes = input.encodeToByteArray()
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val isUnreserved = (c in 'A'.code..'Z'.code) ||
                (c in 'a'.code..'z'.code) ||
                (c in '0'.code..'9'.code) ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
            if (isUnreserved) {
                sb.append(c.toChar())
            } else {
                sb.append('%')
                sb.append(hex[(c ushr 4) and 0x0F])
                sb.append(hex[c and 0x0F])
            }
        }
        return sb.toString()
    }
}
