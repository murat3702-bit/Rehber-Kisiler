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
    val darkTheme: Boolean = true,
    /** Kişi listesinde isim altında telefon numarası gösterilsin mi (BottomSheet'te her zaman görünür). */
    val showNumberInList: Boolean = true,
    /** Kişi satırının sağında yeşil doğrudan arama ikonu gösterilsin mi. */
    val showCallIcon: Boolean = true,
    /** WhatsApp kaydı olmayan kişilerde (sabit hat vb.) BottomSheet'teki WhatsApp bölümü gizlensin mi. */
    val hideWhatsAppIfMissing: Boolean = true
) {
    companion object {
        // Yalnızca bu üç metin ayarlanabilir; buton, sekme, etiket, tarih, adres ve özet metinleri standart boyuttadır.
        /** Kişi adı: 14–24 sp. */
        const val NAME_MIN = 14
        const val NAME_MAX = 24
        const val NAME_DEFAULT = 20

        /** Telefon numarası: 12–22 sp. */
        const val PHONE_MIN = 12
        const val PHONE_MAX = 22
        const val PHONE_DEFAULT = 16

        /** Arama kutusu: 14–16 sp. */
        const val SEARCH_MIN = 14
        const val SEARCH_MAX = 16
        const val SEARCH_DEFAULT = 16

        fun clampName(v: Int): Int = v.coerceIn(NAME_MIN, NAME_MAX)
        fun clampPhone(v: Int): Int = v.coerceIn(PHONE_MIN, PHONE_MAX)
        fun clampSearch(v: Int): Int = v.coerceIn(SEARCH_MIN, SEARCH_MAX)
    }

    /** Her değer kendi aralığına sabitlenmiş kopya (okurken ve kaydederken kullanılır). */
    fun clamped(): AppSettings = copy(
        nameSp = clampName(nameSp),
        phoneSp = clampPhone(phoneSp),
        searchSp = clampSearch(searchSp)
    )
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        // "_v2": eski sürümdeki farklı aralık/varsayılanlar yeni varsayılanlarla ezilsin diye yeni anahtarlar.
        val NAME_SP = intPreferencesKey("name_sp_v2")
        val PHONE_SP = intPreferencesKey("phone_sp_v2")
        val SEARCH_SP = intPreferencesKey("search_sp_v2")
        val DARK = booleanPreferencesKey("dark_theme")
        val SHOW_NUMBER = booleanPreferencesKey("show_number_in_list")
        val SHOW_CALL_ICON = booleanPreferencesKey("show_call_icon")
        val HIDE_WA_IF_MISSING = booleanPreferencesKey("hide_whatsapp_if_missing")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            // Eski 16–32 sp sürümünden kalan değerler yeni aralıklara sabitlenir (clamp).
            nameSp = AppSettings.clampName(p[Keys.NAME_SP] ?: AppSettings.NAME_DEFAULT),
            phoneSp = AppSettings.clampPhone(p[Keys.PHONE_SP] ?: AppSettings.PHONE_DEFAULT),
            searchSp = AppSettings.clampSearch(p[Keys.SEARCH_SP] ?: AppSettings.SEARCH_DEFAULT),
            darkTheme = p[Keys.DARK] ?: true,
            showNumberInList = p[Keys.SHOW_NUMBER] ?: true,
            showCallIcon = p[Keys.SHOW_CALL_ICON] ?: true,
            hideWhatsAppIfMissing = p[Keys.HIDE_WA_IF_MISSING] ?: true
        )
    }

    suspend fun save(settings: AppSettings) {
        val s = settings.clamped()
        context.dataStore.edit { p ->
            p[Keys.NAME_SP] = s.nameSp
            p[Keys.PHONE_SP] = s.phoneSp
            p[Keys.SEARCH_SP] = s.searchSp
            p[Keys.DARK] = s.darkTheme
            p[Keys.SHOW_NUMBER] = s.showNumberInList
            p[Keys.SHOW_CALL_ICON] = s.showCallIcon
            p[Keys.HIDE_WA_IF_MISSING] = s.hideWhatsAppIfMissing
        }
    }
}
