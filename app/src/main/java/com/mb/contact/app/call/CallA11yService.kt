package com.mb.contact.app.call

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Görüşme kaydı için Erişilebilirlik hizmeti. Ekran içeriği okumaz, hiçbir eylem yapmaz.
 *
 * Neden gerekli: Android 10+ çağrı sırasında sıradan uygulamaların mikrofon yakalamasını sessiz (amp0)
 * verir. Uygulamanın kendi UID'sinde etkin bir Erişilebilirlik hizmeti olduğunda ses politikası bu UID'yi
 * "erişilebilirlik istemcisi" sayar ve uygulama ön plandayken VOICE_RECOGNITION yakalamasına izin verir.
 * ACR Phone + APH aynı yöntemi kullanır; burada ayrı uygulama yerine Rehber'in içindedir.
 */
class CallA11yService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        super.onDestroy()
    }

    companion object {
        /** Sistem hizmete şu an bağlı mı (uygulama süreci içinden). */
        @Volatile
        var connected = false
            private set

        /** Ayarlarda etkin mi (süreç yeniden başlasa da doğru sonuç verir). */
        fun isEnabled(ctx: Context): Boolean = try {
            val me = ComponentName(ctx, CallA11yService::class.java)
            val list = Settings.Secure.getString(
                ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            list.split(':').any { ComponentName.unflattenFromString(it) == me }
        } catch (e: Exception) {
            false
        }

        /** Sistem Erişilebilirlik ayarlarını açar. */
        fun openSettings(ctx: Context): Boolean = try {
            ctx.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: Exception) {
            false
        }

        /** Android 13 "Kısıtlanmış ayar" için uygulama bilgisi sayfası (⋮ > Kısıtlanmış ayarlara izin ver). */
        fun openAppInfo(ctx: Context): Boolean = try {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.fromParts("package", ctx.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: Exception) {
            false
        }
    }
}
