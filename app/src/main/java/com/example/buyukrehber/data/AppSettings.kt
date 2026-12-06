package com.example.buyukrehber.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class AppSettings(
    val nameSp: Int = NAME_DEFAULT,
    val phoneSp: Int = PHONE_DEFAULT,
    val searchSp: Int = SEARCH_DEFAULT,
    val darkTheme: Boolean = true
) {
    companion object {
        /** Kişi adı, telefon numarası ve arama kutusu için ortak aralık. */
        const val SIZE_MIN = 16
        const val SIZE_MAX = 32

        const val NAME_DEFAULT = 28
        const val PHONE_DEFAULT = 20
        const val SEARCH_DEFAULT = 20
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        // "_v2": eski sürümdeki farklı aralık/varsayılanlar yeni varsayılanlarla ezilsin diye yeni anahtarlar.
        val NAME_SP = intPreferencesKey("name_sp_v2")
        val PHONE_SP = intPreferencesKey("phone_sp_v2")
        val SEARCH_SP = intPreferencesKey("search_sp_v2")
        val DARK = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            nameSp = (p[Keys.NAME_SP] ?: AppSettings.NAME_DEFAULT)
                .coerceIn(AppSettings.SIZE_MIN, AppSettings.SIZE_MAX),
            phoneSp = (p[Keys.PHONE_SP] ?: AppSettings.PHONE_DEFAULT)
                .coerceIn(AppSettings.SIZE_MIN, AppSettings.SIZE_MAX),
            searchSp = (p[Keys.SEARCH_SP] ?: AppSettings.SEARCH_DEFAULT)
                .coerceIn(AppSettings.SIZE_MIN, AppSettings.SIZE_MAX),
            darkTheme = p[Keys.DARK] ?: true
        )
    }

    suspend fun save(s: AppSettings) {
        context.dataStore.edit { p ->
            p[Keys.NAME_SP] = s.nameSp
            p[Keys.PHONE_SP] = s.phoneSp
            p[Keys.SEARCH_SP] = s.searchSp
            p[Keys.DARK] = s.darkTheme
        }
    }
}
