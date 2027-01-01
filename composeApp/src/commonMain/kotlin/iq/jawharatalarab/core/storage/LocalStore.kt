package iq.jawharatalarab.core.storage

import com.russhwolf.settings.Settings
import iq.jawharatalarab.data.CartItem
import iq.jawharatalarab.data.SavedOrderRef
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class LocalStore(
    private val settings: Settings = Settings(),
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    /** Clears stale demo/prod cart, demo orders, and pending request state when switching backend mode. */
    fun ensureDataMode(mode: String) {
        val prev = settings.getStringOrNull(KEY_DATA_MODE)
        if (prev != null && prev != mode) {
            saveCart(emptyList())
            saveOrders(emptyList())
            clearPendingRequestState()
        }
        settings.putString(KEY_DATA_MODE, mode)
    }

    fun loadPendingRequestId(): String? = settings.getStringOrNull(KEY_PENDING_REQ_ID)

    fun savePendingRequestId(requestId: String) {
        settings.putString(KEY_PENDING_REQ_ID, requestId)
    }

    fun loadHasAttemptedSubmit(): Boolean = settings.getBoolean(KEY_HAS_ATTEMPTED_SUBMIT, false)

    fun saveHasAttemptedSubmit(attempted: Boolean) {
        settings.putBoolean(KEY_HAS_ATTEMPTED_SUBMIT, attempted)
    }

    fun clearPendingRequestState() {
        settings.remove(KEY_PENDING_REQ_ID)
        settings.remove(KEY_HAS_ATTEMPTED_SUBMIT)
    }

    fun loadCart(): List<CartItem> = runCatching {
        val raw = settings.getStringOrNull(KEY_CART) ?: return emptyList()
        json.decodeFromString<List<CartItem>>(raw)
    }.getOrDefault(emptyList())

    fun saveCart(items: List<CartItem>) {
        settings.putString(KEY_CART, json.encodeToString(items))
    }

    fun loadFavorites(): Set<String> = runCatching {
        val raw = settings.getStringOrNull(KEY_FAVS) ?: return emptySet()
        json.decodeFromString<Set<String>>(raw)
    }.getOrDefault(emptySet())

    fun saveFavorites(ids: Set<String>) {
        settings.putString(KEY_FAVS, json.encodeToString(ids))
    }

    fun loadSavedOrders(): List<SavedOrderRef> = runCatching {
        val raw = settings.getStringOrNull(KEY_ORDERS) ?: return emptyList()
        json.decodeFromString<List<SavedOrderRef>>(raw)
    }.getOrDefault(emptyList())

    fun saveOrders(orders: List<SavedOrderRef>) {
        settings.putString(KEY_ORDERS, json.encodeToString(orders))
    }

    companion object {
        private const val KEY_DATA_MODE = "ja_data_mode_v1"
        private const val KEY_CART = "ja_cart_v1"
        private const val KEY_FAVS = "ja_favs_v1"
        private const val KEY_ORDERS = "ja_orders_v1"
        private const val KEY_PENDING_REQ_ID = "ja_pending_req_id_v1"
        private const val KEY_HAS_ATTEMPTED_SUBMIT = "ja_has_attempted_submit_v1"
    }
}
