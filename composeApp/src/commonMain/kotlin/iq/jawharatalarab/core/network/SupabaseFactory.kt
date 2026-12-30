package iq.jawharatalarab.core.network

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import iq.jawharatalarab.core.config.AppConfig

object SupabaseFactory {
    val client: SupabaseClient? by lazy {
        if (!AppConfig.isSupabaseConfigured) return@lazy null
        createSupabaseClient(
            supabaseUrl = AppConfig.SUPABASE_URL,
            supabaseKey = AppConfig.SUPABASE_ANON_KEY
        ) {
            install(Postgrest)
            install(Functions)
            install(Storage)
        }
    }
}
