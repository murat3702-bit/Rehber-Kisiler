package com.mb.contact.app.call

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager

/** Varsayılan Telefon Uygulaması (ROLE_DIALER) yardımcıları. */
object DialerRole {

    /** Bu uygulama şu an cihazın varsayılan telefon uygulaması mı? */
    fun isDefault(context: Context): Boolean {
        try {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                return rm.isRoleHeld(RoleManager.ROLE_DIALER)
            }
        } catch (e: Exception) {
            // rol servisi okunamadı → TelecomManager ile dene
        }
        return try {
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage == context.packageName
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Kullanıcıdan varsayılan telefon uygulaması olmayı isteyen sistem intent'i.
     * Zaten varsayılansak null döner. Rol servisi yoksa eski ACTION_CHANGE_DEFAULT_DIALER kullanılır.
     */
    fun requestIntent(context: Context): Intent? {
        if (isDefault(context)) return null
        try {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                return rm.createRequestRoleIntent(RoleManager.ROLE_DIALER)
            }
        } catch (e: Exception) {
            // eski yönteme düş
        }
        return Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
            .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, context.packageName)
    }
}
