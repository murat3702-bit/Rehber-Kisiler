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
        const val NAME_MIN = 20
        const val NAME_MAX = 38
        const val NAME_DEFAULT = 28

        const val PHONE_MIN = 14
        const val PHONE_MAX = 28
        const val PHONE_DEFAULT = 17

        const val SEARCH_MIN = 16
        const val SEARCH_MAX = 30
        const val SEARCH_DEFAULT = 20
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val NAME_SP = intPreferencesKey("name_sp")
        val PHONE_SP = intPreferencesKey("phone_sp")
        val SEARCH_SP = intPreferencesKey("search_sp")
        val DARK = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            nameSp = (p[Keys.NAME_SP] ?: AppSettings.NAME_DEFAULT)
                .coerceIn(AppSettings.NAME_MIN, AppSettings.NAME_MAX),
            phoneSp = (p[Keys.PHONE_SP] ?: AppSettings.PHONE_DEFAULT)
                .coerceIn(AppSettings.PHONE_MIN, AppSettings.PHONE_MAX),
            searchSp = (p[Keys.SEARCH_SP] ?: AppSettings.SEARCH_DEFAULT)
                .coerceIn(AppSettings.SEARCH_MIN, AppSettings.SEARCH_MAX),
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
