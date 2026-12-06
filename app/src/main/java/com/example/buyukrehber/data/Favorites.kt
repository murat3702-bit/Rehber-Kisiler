package com.example.buyukrehber.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Favoriler ayarlardan ayrı bir DataStore dosyasında tutulur. */
private val Context.favoritesStore: DataStore<Preferences> by preferencesDataStore(name = "favorites")

/**
 * Uygulama içi favori (yıldızlı) kişiler: CONTACT_ID listesi, kullanıcının belirlediği sırayla
 * (en üstteki ilk eleman). Liste aynı zamanda favori kümesidir.
 */
class FavoritesRepository(private val context: Context) {

    private object Keys {
        val ORDER = stringPreferencesKey("favorite_order")
        /** İlk açılışta sistem rehberindeki yıldızlı kişilerle bir kez doldurulduğunu belirtir. */
        val INITIALIZED = booleanPreferencesKey("favorites_initialized")
    }

    /** null = henüz hiç kaydedilmedi (ilk açılış). */
    val favoritesFlow: Flow<List<Long>?> = context.favoritesStore.data.map { p ->
        if (p[Keys.INITIALIZED] != true) null else decode(p[Keys.ORDER])
    }

    suspend fun save(ids: List<Long>) {
        context.favoritesStore.edit { p ->
            p[Keys.ORDER] = ids.joinToString(",")
            p[Keys.INITIALIZED] = true
        }
    }

    private fun decode(raw: String?): List<Long> =
        raw.orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .distinct()
}
