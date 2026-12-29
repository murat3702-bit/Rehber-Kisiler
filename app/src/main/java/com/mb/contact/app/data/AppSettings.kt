package com.mb.contact.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Gelen arama ekranındaki kişi resmi görünümü (Ayarlar'da kalıcı). */
enum class CallAvatarMode(val id: Int) {
    /** Avatar alanı hiç görünmez. */
    OFF(0),
    /** Mevcut boyut (1.0 kat). */
    NORMAL(1),
    /** Mevcut boyutun 1.5 katı. */
    LARGE(2);

    companion object {
        fun fromId(id: Int?): CallAvatarMode = values().firstOrNull { it.id == id } ?: NORMAL
    }
}

data class AppSettings(
    val nameSp: Int = NAME_DEFAULT,
    val phoneSp: Int = PHONE_DEFAULT,
    val searchSp: Int = SEARCH_DEFAULT,
    val darkTheme: Boolean = true,
    /** Kişi listesinde isim altında telefon numarası gösterilsin mi (BottomSheet'te her zaman görünür). */
    val showNumberInList: Boolean = true,
    /** Kişi satırının sağında yeşil doğrudan arama ikonu gösterilsin mi. */
    val showCallIcon: Boolean = true,
    /** Satırı kaydırarak ara (sağa) / SMS (sola); yalnızca [showCallIcon] kapalıyken etkindir. */
    val swipeToCallSms: Boolean = false,
    /** Gelen arama ekranı teması: "default", "vertical", "horizontal" veya "reversed". */
    val incomingCallTheme: String = "default",
    /** Aramada flaş uyarısı (varsayılan kapalı). */
    val flashAlert: Boolean = false,
    /** Flaş yalnızca zil sessizde veya titreşimdeyken yanar. */
    val flashOnlySilent: Boolean = false,
    /** Flaş ritmi: [FlashRhythm.key]. */
    val flashRhythm: String = FlashRhythm.BALANCED.key,
    /** "Özel aralık": açık süre (ms), [FLASH_ON_MIN]..[FLASH_ON_MAX]. */
    val flashOnMs: Int = FLASH_ON_DEFAULT,
    /** "Özel aralık": kapalı süre (ms), [FLASH_OFF_MIN]..[FLASH_OFF_MAX]. */
    val flashOffMs: Int = FLASH_OFF_DEFAULT,
    /** WhatsApp kaydı olmayan kişilerde (sabit hat vb.) BottomSheet'teki WhatsApp bölümü gizlensin mi. */
    val hideWhatsAppIfMissing: Boolean = true,
    /** Kişi satırlarında profil resmi / avatar gösterilsin mi. */
    val showPhoto: Boolean = true,
    /** Listede yalnızca telefon numarası olan kişiler gösterilsin mi. */
    val onlyWithPhone: Boolean = true,
    /** Sıralama: false = ada göre, true = soyada göre. */
    val sortByLastName: Boolean = false,
    /** İsim biçimi: false = "Ad Soyad", true = "Soyad, Ad". */
    val lastNameFirst: Boolean = false,
    /** Gelen çağrı: false = dokunarak cevapla/reddet, true = kaydırarak cevapla/reddet. */
    val answerBySwipe: Boolean = false,
    /** true = gelen aramada kayan bildirim yok, ekran açık/kilitli fark etmeksizin tam ekran arama açılır. */
    val alwaysFullScreenCall: Boolean = false,
    /** Gelen aramada kayan kart yerine "Dynamic Island" arama adası (varsayılan kapalı). */
    val dynamicIsland: Boolean = false,
    /** Görüşme cevaplandığında ve bittiğinde kısa titreşim. */
    val vibrateOnCall: Boolean = true,
    /** Numaraya tıklanıp arama başlatıldığında ve çağrı bağlanmadan iptal edildiğinde kısa titreşim. */
    val vibrateOnDial: Boolean = true,
    /** Gelen arama ekranındaki kişi resmi: Avatar Yok / Normal / Büyük. */
    val callAvatarMode: CallAvatarMode = CallAvatarMode.NORMAL,
    /** Görüşme kaydı: Aktif (true) ise konuşma ekranında kayıt düğmesi görünür. Varsayılan Pasif. */
    val callRecording: Boolean = false,
    /** Kullanıcının seçtiği kayıt klasörü (SAF ağaç URI'si); boşsa varsayılan klasör kullanılır. */
    val recordFolderUri: String = "",
    /** Seçili klasörün Ayarlar'da gösterilen okunur adı/yolu. */
    val recordFolderName: String = "",
    /** Kayıt sürerken çağrı sesini en yükseğe al (karşı tarafın sesi kayıtta belirgin olsun). */
    val boostCallVolume: Boolean = true,
    /** Kayıtta gelen sesi güçlendir (yazılımsal otomatik kazanç): 0 = kapalı, 1 = orta, 2 = yüksek. */
    val recordGainLevel: Int = 2,
    /** Kısık sesleri öne çekme hedef seviyesi (zarf): 1500 = hafif, 1800 = varsayılan, 2200 = belirgin. */
    val recordTargetLevel: Int = RECORD_TARGET_DEFAULT,
    /** Arayüz dili: "system", "tr" veya "en". */
    val language: String = "system",
    /** Vurgu rengi: "green", "orange" veya "blue". */
    val accent: String = "green"
) {
    companion object {
        val RECORD_TARGET_LEVELS = intArrayOf(1500, 1800, 2200)
        const val RECORD_TARGET_DEFAULT = 1800

        /** Kayıtlı değeri izin verilen seçeneklerden en yakınına çeker. */
        fun clampRecordTarget(v: Int): Int = RECORD_TARGET_LEVELS.minByOrNull { kotlin.math.abs(it - v) } ?: RECORD_TARGET_DEFAULT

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
    /** Konuşma ekranında kişi resmi: "Avatar Yok" dışındaki seçeneklerde (eski ayarla aynı davranış) görünür. */
    val showPhotoInCalls: Boolean get() = callAvatarMode != CallAvatarMode.OFF

    fun clamped(): AppSettings = copy(
        nameSp = clampName(nameSp),
        phoneSp = clampPhone(phoneSp),
        searchSp = clampSearch(searchSp),
        recordTargetLevel = clampRecordTarget(recordTargetLevel),
        flashOnMs = flashOnMs.coerceIn(FLASH_ON_MIN, FLASH_ON_MAX),
        flashOffMs = flashOffMs.coerceIn(FLASH_OFF_MIN, FLASH_OFF_MAX)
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
        val ACCENT = stringPreferencesKey("accent_color")
        val LANGUAGE = stringPreferencesKey("app_language")
        val SHOW_NUMBER = booleanPreferencesKey("show_number_in_list")
        val SHOW_CALL_ICON = booleanPreferencesKey("show_call_icon")
        val HIDE_WA_IF_MISSING = booleanPreferencesKey("hide_whatsapp_if_missing")
        val SHOW_PHOTO = booleanPreferencesKey("show_photo")
        val ONLY_WITH_PHONE = booleanPreferencesKey("only_with_phone")
        val SORT_BY_LAST = booleanPreferencesKey("sort_by_last_name")
        val LAST_NAME_FIRST = booleanPreferencesKey("last_name_first")
        val FLASH_ALERT = booleanPreferencesKey("flash_alert")
        val FLASH_ONLY_SILENT = booleanPreferencesKey("flash_only_silent")
        val FLASH_RHYTHM = stringPreferencesKey("flash_rhythm")
        val FLASH_ON_MS = intPreferencesKey("flash_on_ms")
        val FLASH_OFF_MS = intPreferencesKey("flash_off_ms")
        val CALL_THEME = stringPreferencesKey("incoming_call_theme")
        val SWIPE_CALL_SMS = booleanPreferencesKey("swipe_call_sms")
        val ANSWER_BY_SWIPE = booleanPreferencesKey("answer_by_swipe")
        val ALWAYS_FULL_SCREEN_CALL = booleanPreferencesKey("always_full_screen_call")
        val DYNAMIC_ISLAND = booleanPreferencesKey("dynamic_island")
        val VIBRATE_ON_CALL = booleanPreferencesKey("vibrate_on_call")
        val VIBRATE_ON_DIAL = booleanPreferencesKey("vibrate_on_dial")
        val SHOW_PHOTO_IN_CALLS = booleanPreferencesKey("show_photo_in_calls") // eski ayar (geçiş için okunur)
        val CALL_AVATAR_MODE = intPreferencesKey("call_avatar_mode")
        val CALL_RECORDING = booleanPreferencesKey("call_recording")
        val RECORD_FOLDER_URI = stringPreferencesKey("record_folder_uri")
        val RECORD_FOLDER_NAME = stringPreferencesKey("record_folder_name")
        val BOOST_CALL_VOLUME = booleanPreferencesKey("boost_call_volume")
        val RECORD_GAIN_LEVEL = intPreferencesKey("record_gain_level")
        val RECORD_TARGET_LEVEL = intPreferencesKey("record_target_level")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            // Eski 16–32 sp sürümünden kalan değerler yeni aralıklara sabitlenir (clamp).
            nameSp = AppSettings.clampName(p[Keys.NAME_SP] ?: AppSettings.NAME_DEFAULT),
            phoneSp = AppSettings.clampPhone(p[Keys.PHONE_SP] ?: AppSettings.PHONE_DEFAULT),
            searchSp = AppSettings.clampSearch(p[Keys.SEARCH_SP] ?: AppSettings.SEARCH_DEFAULT),
            darkTheme = p[Keys.DARK] ?: true,
            language = p[Keys.LANGUAGE] ?: "system",
            accent = p[Keys.ACCENT] ?: "green",
            showNumberInList = p[Keys.SHOW_NUMBER] ?: true,
            showCallIcon = p[Keys.SHOW_CALL_ICON] ?: true,
            swipeToCallSms = p[Keys.SWIPE_CALL_SMS] ?: false,
            incomingCallTheme = p[Keys.CALL_THEME] ?: "default",
            flashAlert = p[Keys.FLASH_ALERT] ?: false,
            flashOnlySilent = p[Keys.FLASH_ONLY_SILENT] ?: false,
            flashRhythm = p[Keys.FLASH_RHYTHM] ?: FlashRhythm.BALANCED.key,
            flashOnMs = (p[Keys.FLASH_ON_MS] ?: FLASH_ON_DEFAULT).coerceIn(FLASH_ON_MIN, FLASH_ON_MAX),
            flashOffMs = (p[Keys.FLASH_OFF_MS] ?: FLASH_OFF_DEFAULT).coerceIn(FLASH_OFF_MIN, FLASH_OFF_MAX),
            hideWhatsAppIfMissing = p[Keys.HIDE_WA_IF_MISSING] ?: true,
            showPhoto = p[Keys.SHOW_PHOTO] ?: true,
            onlyWithPhone = p[Keys.ONLY_WITH_PHONE] ?: true,
            sortByLastName = p[Keys.SORT_BY_LAST] ?: false,
            lastNameFirst = p[Keys.LAST_NAME_FIRST] ?: false,
            answerBySwipe = p[Keys.ANSWER_BY_SWIPE] ?: false,
            alwaysFullScreenCall = p[Keys.ALWAYS_FULL_SCREEN_CALL] ?: false,
            dynamicIsland = p[Keys.DYNAMIC_ISLAND] ?: false,
            vibrateOnCall = p[Keys.VIBRATE_ON_CALL] ?: true,
            vibrateOnDial = p[Keys.VIBRATE_ON_DIAL] ?: true,
            // Yeni anahtar yoksa eski aç/kapat ayarı korunur: açık -> Normal, kapalı -> Avatar Yok.
            callAvatarMode = p[Keys.CALL_AVATAR_MODE]?.let { CallAvatarMode.fromId(it) }
                ?: if (p[Keys.SHOW_PHOTO_IN_CALLS] == false) CallAvatarMode.OFF else CallAvatarMode.NORMAL,
            callRecording = p[Keys.CALL_RECORDING] ?: false,
            recordFolderUri = p[Keys.RECORD_FOLDER_URI].orEmpty(),
            recordFolderName = p[Keys.RECORD_FOLDER_NAME].orEmpty(),
            boostCallVolume = p[Keys.BOOST_CALL_VOLUME] ?: true,
            recordGainLevel = (p[Keys.RECORD_GAIN_LEVEL] ?: 2).coerceIn(0, 2),
            recordTargetLevel = AppSettings.clampRecordTarget(
                p[Keys.RECORD_TARGET_LEVEL] ?: AppSettings.RECORD_TARGET_DEFAULT
            )
        )
    }

    suspend fun save(settings: AppSettings) {
        val s = settings.clamped()
        context.dataStore.edit { p ->
            p[Keys.NAME_SP] = s.nameSp
            p[Keys.PHONE_SP] = s.phoneSp
            p[Keys.SEARCH_SP] = s.searchSp
            p[Keys.DARK] = s.darkTheme
            p[Keys.LANGUAGE] = s.language
            p[Keys.ACCENT] = s.accent
            p[Keys.SHOW_NUMBER] = s.showNumberInList
            p[Keys.SHOW_CALL_ICON] = s.showCallIcon
            p[Keys.SWIPE_CALL_SMS] = s.swipeToCallSms
            p[Keys.CALL_THEME] = s.incomingCallTheme
            p[Keys.FLASH_ALERT] = s.flashAlert
            p[Keys.FLASH_ONLY_SILENT] = s.flashOnlySilent
            p[Keys.FLASH_RHYTHM] = s.flashRhythm
            p[Keys.FLASH_ON_MS] = s.flashOnMs
            p[Keys.FLASH_OFF_MS] = s.flashOffMs
            p[Keys.HIDE_WA_IF_MISSING] = s.hideWhatsAppIfMissing
            p[Keys.SHOW_PHOTO] = s.showPhoto
            p[Keys.ONLY_WITH_PHONE] = s.onlyWithPhone
            p[Keys.SORT_BY_LAST] = s.sortByLastName
            p[Keys.LAST_NAME_FIRST] = s.lastNameFirst
            p[Keys.ANSWER_BY_SWIPE] = s.answerBySwipe
            p[Keys.ALWAYS_FULL_SCREEN_CALL] = s.alwaysFullScreenCall
            p[Keys.DYNAMIC_ISLAND] = s.dynamicIsland
            p[Keys.VIBRATE_ON_CALL] = s.vibrateOnCall
            p[Keys.VIBRATE_ON_DIAL] = s.vibrateOnDial
            p[Keys.CALL_AVATAR_MODE] = s.callAvatarMode.id
            p[Keys.CALL_RECORDING] = s.callRecording
            p[Keys.RECORD_FOLDER_URI] = s.recordFolderUri
            p[Keys.RECORD_FOLDER_NAME] = s.recordFolderName
            p[Keys.BOOST_CALL_VOLUME] = s.boostCallVolume
            p[Keys.RECORD_GAIN_LEVEL] = s.recordGainLevel.coerceIn(0, 2)
            p[Keys.RECORD_TARGET_LEVEL] = s.recordTargetLevel
        }
    }
}

/** Gelen arama ekranı teması (Ayarlar > Gelen arama teması). */
enum class IncomingCallTheme(val key: String) {
    /** Mevcut düzen: Yanıtla solda, Reddet sağda. */
    DEFAULT("default"),
    /** Ortada tutamaç: yukarı kaydır = yanıtla, aşağı kaydır = reddet. */
    VERTICAL("vertical"),
    /** Kapsül ray: sağa kaydır = yanıtla, sola kaydır = reddet. */
    HORIZONTAL("horizontal"),
    /** Varsayılanın tersi: Reddet solda, Yanıtla sağda. */
    REVERSED("reversed");

    companion object {
        fun fromKey(key: String?): IncomingCallTheme = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

// ---- Aramada flaş uyarısı: zamanlama sabitleri (tek yer) ----

const val FLASH_ON_MIN = 50
const val FLASH_ON_MAX = 400
const val FLASH_ON_DEFAULT = 120
const val FLASH_OFF_MIN = 200
const val FLASH_OFF_MAX = 2000
const val FLASH_OFF_DEFAULT = 600

/** Flaş ritmi. [steps]: sırayla açık/kapalı/açık/kapalı… süreleri (ms); "Özel"de ayardan gelir. */
enum class FlashRhythm(val key: String, private val steps: LongArray?) {
    SLOW("slow", longArrayOf(150, 1000)),
    BALANCED("balanced", longArrayOf(120, 600)),
    FAST("fast", longArrayOf(80, 250)),
    DOUBLE("double", longArrayOf(80, 80, 80, 900)),
    CUSTOM("custom", null);

    /** Açık ile başlayan, çift uzunlukta süre dizisi. */
    fun pattern(onMs: Int, offMs: Int): LongArray =
        steps ?: longArrayOf(
            onMs.coerceIn(FLASH_ON_MIN, FLASH_ON_MAX).toLong(),
            offMs.coerceIn(FLASH_OFF_MIN, FLASH_OFF_MAX).toLong()
        )

    companion object {
        fun fromKey(key: String?): FlashRhythm = entries.firstOrNull { it.key == key } ?: BALANCED

        fun patternOf(s: AppSettings): LongArray = fromKey(s.flashRhythm).pattern(s.flashOnMs, s.flashOffMs)
    }
}
