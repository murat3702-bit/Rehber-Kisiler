package com.mb.contact.app

import android.app.Application
import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.annotation.StringRes
import com.mb.contact.app.call.RecordingBalanceQueue
import com.mb.contact.app.data.SettingsRepository
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class RehberApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        RecordingBalanceQueue.restore(this)
        // Kayıtlı dil (ör. yedekten geri yüklenen DataStore) sistemdekinden farklıysa uygulanır.
        CoroutineScope(Dispatchers.Main).launch {
            runCatching { AppLanguage.apply(this@RehberApp, SettingsRepository(this@RehberApp).settingsFlow.first().language) }
        }
    }

    companion object {
        lateinit var instance: RehberApp
            private set
    }
}

/** Seçili uygulama dilindeki metin; Compose dışında (bildirim, ViewModel, veri) da kullanılabilir. */
fun str(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) RehberApp.instance.getString(id) else RehberApp.instance.getString(id, *args)

/** Tarih/saat biçimlendirmede arayüz diliyle aynı yerel ayar. */
fun uiLocale(): Locale = Locale.forLanguageTag(str(R.string.lang_code))

object AppLanguage {
    const val SYSTEM = "system"
    const val TURKISH = "tr"
    const val ENGLISH = "en"

    /** Android 13+ uygulama dili; açık ekranlar kendiliğinden yeniden çizilir. */
    fun apply(context: Context, language: String) {
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        val wanted = if (language == SYSTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(language)
        if (manager.applicationLocales != wanted) manager.applicationLocales = wanted
    }
}
