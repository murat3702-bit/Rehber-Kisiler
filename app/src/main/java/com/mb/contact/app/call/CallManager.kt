package com.mb.contact.app.call

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.TelephonyManager
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mb.contact.app.data.SettingsRepository
import com.mb.contact.app.data.normalizePhone
import com.mb.contact.app.ui.CallParty
import com.mb.contact.app.ui.relativeDayLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CallPhase { NONE, RINGING, DIALING, SELECT_ACCOUNT, ACTIVE, HOLDING, ENDING }

@Immutable
data class AccountChoice(val handle: PhoneAccountHandle, val label: String)

/** Çağrı ekranının tek kaynağı: Compose bu durumu okuyup yeniden çizer. */
@Immutable
data class CallUiState(
    val phase: CallPhase = CallPhase.NONE,
    val party: CallParty = CallParty("", ""),
    val connectTimeMillis: Long = 0L,
    val muted: Boolean = false,
    val route: Int = 0,
    val supportedRoutes: Int = 0,
    val lastCallText: String = "",
    val canHold: Boolean = true,
    val accounts: List<AccountChoice> = emptyList()
)

/**
 * Telecom [Call] nesnelerini tutar, [CallUiState]'e çevirir ve Callin.ui kontrollerini gerçek
 * Android çağrı API'lerine bağlar. Tüm Telecom geri çağrıları ana iş parçacığında gelir.
 */
object CallManager {

    var ui by mutableStateOf(CallUiState())
        private set

    private val calls = ArrayList<Call>()
    private val parties = HashMap<Call, CallParty>()
    private val lastTexts = HashMap<Call, String>()

    private var service: InCallService? = null
    private var appContext: Context? = null
    private var muted = false
    private var route = 0
    private var supportedRoutes = 0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var vibrateEnabled = true
    private var recordingEnabled = false
    private var recordFolderUri = ""
    private var boostCallVolume = true
    private var recordGainLevel = 2
    private var recordTargetLevel = 1800

    /** Kaydı yapılan çağrı: bu çağrı bitince/kaldırılınca kayıt otomatik durur, parça sayacı sıfırlanır. */
    private var recordingCall: Call? = null
    private var settingsJob: Job? = null

    /** Cevaplanmış (bir kez ACTIVE olmuş) çağrılar: titreşim tekrarını ve "bitti" titreşimini yönetir. */
    private val activated = HashSet<Call>()

    /** Giden (arama aşamasındaki) çağrılar: bağlanmadan kaldırılırsa "iptal" titreşimi verilir. */
    private val dialed = HashSet<Call>()

    /** Çalmış (RINGING olmuş) gelen çağrılar: cevaplanmadan bitenler için cevapsız arama bildirimi. */
    private val rang = HashSet<Call>()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_RINGING) rang.add(call)
            if (state == Call.STATE_DIALING || state == Call.STATE_CONNECTING) dialed.add(call)
            if (state == Call.STATE_ACTIVE && activated.add(call)) vibrate(answered = true)
            if ((state == Call.STATE_DISCONNECTED || state == Call.STATE_DISCONNECTING) && call === recordingCall) {
                finishRecording()
            }
            refresh()
        }
        override fun onDetailsChanged(call: Call, details: Call.Details) = refresh()
    }

    // ------------------------------------------------------------------ servis yaşam döngüsü

    @Suppress("DEPRECATION")
    fun attach(s: InCallService) {
        service = s
        appContext = s.applicationContext
        // Titreşim tercihi ayarlardan canlı izlenir.
        settingsJob?.cancel()
        val repo = SettingsRepository(s.applicationContext)
        settingsJob = scope.launch {
            try {
                repo.settingsFlow.collect {
                    vibrateEnabled = it.vibrateOnCall
                    CallNotifier.alwaysFullScreen = it.alwaysFullScreenCall
                    CallNotifier.setDynamicIsland(s.applicationContext, it.dynamicIsland)
                    if (it.alwaysFullScreenCall && CallNotifier.ringingOnActiveScreen()) {
                        CallNotifier.forceFullScreen(s.applicationContext)
                        launchCallUi()
                    }
                    CallVibrator.dialEnabled = it.vibrateOnDial
                    CallFlasher.settings = it
                    recordFolderUri = it.recordFolderUri
                    boostCallVolume = it.boostCallVolume
                    recordGainLevel = it.recordGainLevel
                    recordTargetLevel = it.recordTargetLevel
                    recordingEnabled = it.callRecording
                    // Ayarlardan Pasif'e alınırsa devam eden kayıt güvenle durdurulup kaydedilir.
                    if (!recordingEnabled && CallRecorder.isRecording) CallRecorder.stop(appContext)
                }
            } catch (e: Exception) {
            }
        }
        onAudioState(s.callAudioState)
    }

    fun detach(s: InCallService) {
        if (service === s) {
            service = null
            CallRinger.reset()
            CallFlasher.stop()
            finishRecording()
            ProximityController.stop()
            CallNotifier.clear(s.applicationContext)
        }
    }

    fun onAudioState(state: CallAudioState?) {
        if (state != null) {
            muted = state.isMuted
            route = state.route
            supportedRoutes = state.supportedRouteMask
        }
        refresh()
    }

    fun onCallAdded(call: Call) {
        if (call in calls) return
        calls.add(call)
        if (call.details.state == Call.STATE_RINGING) rang.add(call)
        if (call.details.state == Call.STATE_ACTIVE) activated.add(call)
        else if (call.details.callDirection == Call.Details.DIRECTION_OUTGOING ||
            call.details.state == Call.STATE_DIALING || call.details.state == Call.STATE_CONNECTING
        ) dialed.add(call)
        call.registerCallback(callback)
        parties[call] = partyFromDetails(call, null)
        refresh()
        resolveAsync(call)

        val state = call.details.state
        if (state == Call.STATE_RINGING) {
            // Ekran açık ve kilit açıkken yalnızca kayar bildirim; kapalı/kilitliyken tam ekran arayüz.
            if (!CallNotifier.ringingOnActiveScreen()) launchCallUi()
        } else if (state == Call.STATE_DIALING ||
            state == Call.STATE_CONNECTING || state == Call.STATE_SELECT_PHONE_ACCOUNT
        ) {
            launchCallUi()
        }
    }

    fun onCallRemoved(call: Call) {
        try {
            call.unregisterCallback(callback)
        } catch (e: Exception) {
        }
        calls.remove(call)
        if (call === recordingCall) finishRecording()
        val wasDialed = dialed.remove(call)
        val wasRinging = rang.remove(call)
        val wasAnswered = call in activated
        if (wasRinging && !wasAnswered) notifyMissedIfNeeded(call)
        if (activated.remove(call)) vibrate(answered = false)
        else if (wasDialed && appContext != null) CallVibrator.canceled(appContext!!)
        parties.remove(call)
        lastTexts.remove(call)
        refresh()
    }

    /** Cevaplanmadan biten gelen çağrı (neden: MISSED) için bildirim; dokununca Aramalar sekmesi açılır. */
    private fun notifyMissedIfNeeded(call: Call) {
        try {
            val ctx = appContext ?: return
            if (call.details.disconnectCause?.code != DisconnectCause.MISSED) return
            val party = parties[call] ?: partyFromDetails(call, null)
            val number = party.number.ifBlank { numberOf(call) }
            val name = if (party.name == party.number) "" else party.name
            CallNotifier.showMissed(ctx, number, name, System.currentTimeMillis())
        } catch (e: Exception) {
            // bildirim hiçbir koşulda servisi düşürmesin
        }
    }

    private fun vibrate(answered: Boolean) {
        val ctx = appContext ?: return
        if (!vibrateEnabled) return
        if (answered) CallVibrator.answered(ctx) else CallVibrator.ended(ctx)
    }

    // ------------------------------------------------------------------ durum üretimi

    private fun primary(): Call? {
        calls.firstOrNull { it.details.state == Call.STATE_RINGING }?.let { return it }
        calls.firstOrNull {
            when (it.details.state) {
                Call.STATE_NEW, Call.STATE_DIALING, Call.STATE_CONNECTING,
                Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_PULLING_CALL, Call.STATE_ACTIVE -> true
                else -> false
            }
        }?.let { return it }
        calls.firstOrNull { it.details.state == Call.STATE_HOLDING }?.let { return it }
        return calls.firstOrNull()
    }

    private fun refresh() {
        try {
            val p = primary()
            if (p == null) {
                ui = CallUiState()
            } else {
                val state = p.details.state
                val phase = when (state) {
                    Call.STATE_RINGING -> CallPhase.RINGING
                    Call.STATE_ACTIVE -> CallPhase.ACTIVE
                    Call.STATE_HOLDING -> CallPhase.HOLDING
                    Call.STATE_SELECT_PHONE_ACCOUNT -> CallPhase.SELECT_ACCOUNT
                    Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> CallPhase.ENDING
                    else -> CallPhase.DIALING
                }
                ui = CallUiState(
                    phase = phase,
                    party = parties[p] ?: partyFromDetails(p, null),
                    connectTimeMillis = p.details.connectTimeMillis,
                    muted = muted,
                    route = route,
                    supportedRoutes = supportedRoutes,
                    lastCallText = lastTexts[p].orEmpty(),
                    canHold = p.details.can(Call.Details.CAPABILITY_HOLD),
                    accounts = if (phase == CallPhase.SELECT_ACCOUNT) accountChoices() else emptyList()
                )
            }
            appContext?.let { CallNotifier.update(it, ui) }
        } catch (e: Exception) {
            // arayüz güncellemesi hiçbir koşulda servisi düşürmemeli
        }
        // Gelen çağrı zili (kişiye özel veya varsayılan).
        try {
            appContext?.let { ctx ->
                val ringing = calls.firstOrNull { it.details.state == Call.STATE_RINGING }
                CallRinger.update(ctx, ringing, ringing?.let { numberOf(it) }.orEmpty(), calls.size > 1)
            }
        } catch (e: Exception) {
        }
        // Yakınlık sensörü: aktif görüşme VEYA giden arama çalarken/bağlanırken (hoparlör kapalıyken);
        // arama bitince/iptal edilince/gelen çağrı çalarken serbest bırakılır.
        try {
            val ctx = appContext
            if (ctx != null) ProximityController.update(ctx, ui.phase, ui.route) else ProximityController.stop()
        } catch (e: Exception) {
        }
    }

    private fun numberOf(call: Call): String =
        call.details.handle?.schemeSpecificPart?.let { Uri.decode(it) }.orEmpty()

    private fun partyFromDetails(call: Call, resolved: Pair<String?, String?>?): CallParty {
        val number = numberOf(call)
        val name = resolved?.first?.takeIf { it.isNotBlank() }
            ?: call.details.contactDisplayName?.takeIf { it.isNotBlank() }
            ?: call.details.callerDisplayName?.takeIf { it.isNotBlank() }
        return if (name != null) {
            CallParty(name, number, resolved?.second)
        } else {
            CallParty(number.ifBlank { str(R.string.unknown_number) }, "", null)
        }
    }

    private fun resolveAsync(call: Call) {
        val ctx = appContext ?: return
        val number = numberOf(call)
        scope.launch {
            val (contact, last) = withContext(Dispatchers.IO) {
                lookupContact(ctx, number) to lastCallText(ctx, number)
            }
            if (call in calls) {
                parties[call] = partyFromDetails(call, contact)
                lastTexts[call] = last
                refresh()
            }
        }
    }

    private fun lookupContact(ctx: Context, number: String): Pair<String?, String?>? {
        if (number.isBlank()) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            ctx.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_URI,
                    ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI
                ),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    // Tam boy resim yoksa küçük resim kullanılır.
                    val photo = c.getString(1)?.takeIf { it.isNotBlank() } ?: c.getString(2)?.takeIf { it.isNotBlank() }
                    c.getString(0) to photo
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun lastCallText(ctx: Context, number: String): String {
        if (number.isBlank()) return str(R.string.no_record)
        return try {
            val key = normalizePhone(number)
            val args = Bundle().apply {
                putInt(ContentResolver.QUERY_ARG_LIMIT, 300)
                putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(CallLog.Calls.DATE))
                putInt(
                    ContentResolver.QUERY_ARG_SORT_DIRECTION,
                    ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                )
            }
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                args, null
            )?.use { c ->
                while (c.moveToNext()) {
                    if (normalizePhone(c.getString(0).orEmpty()) == key) {
                        return@use relativeDayLabel(c.getLong(1))
                    }
                }
                str(R.string.no_record)
            } ?: str(R.string.no_record)
        } catch (e: Exception) {
            str(R.string.no_record)
        }
    }

    @Suppress("MissingPermission")
    private fun accountChoices(): List<AccountChoice> {
        return try {
            val tm = appContext?.getSystemService(TelecomManager::class.java) ?: return emptyList()
            tm.callCapablePhoneAccounts.map { h ->
                AccountChoice(h, tm.getPhoneAccount(h)?.label?.toString() ?: str(R.string.line))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ------------------------------------------------------------------ Callin.ui eylemleri

    /** Gelen çağrıyı cevapla. */
    fun answer() = safe { primary()?.answer(VideoProfile.STATE_AUDIO_ONLY) }

    /** Gelen çağrıyı reddet. */
    fun decline() = safe { primary()?.reject(false, null) }

    /** Şu an çalan çağrı nesnesi (yoksa null). */
    fun ringingCall(): Call? = calls.firstOrNull { it.details.state == Call.STATE_RINGING }

    /** Çalan çağrının ham numarası (kayıtsız arayanda [CallParty.number] boş olduğu için buradan alınır). */
    fun ringingNumber(): String = ringingCall()?.let { numberOf(it) }.orEmpty()

    /** Çalan çağrının geldiği SIM (bulunamazsa null). */
    @Suppress("MissingPermission")
    fun ringingSubscriptionId(ctx: Context): Int? = try {
        ringingCall()?.details?.accountHandle?.let { handle ->
            ctx.getSystemService(TelephonyManager::class.java)?.getSubscriptionId(handle)
        }?.takeIf { it >= 0 }
    } catch (e: Exception) {
        null
    }

    /** Çağrıyı kapat / sonlandır. */
    fun hangUp() = safe { primary()?.disconnect() }

    fun toggleHold() = safe {
        val p = primary() ?: return@safe
        if (p.details.state == Call.STATE_HOLDING) p.unhold() else p.hold()
    }

    fun toggleMute() = safe { service?.setMuted(!muted) }

    /** Hoparlör açıkken kapatırsa kulaklık/ahize rotasına döner. */
    fun toggleSpeaker() = safe {
        val s = service ?: return@safe
        s.setAudioRoute(
            if (route == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_WIRED_OR_EARPIECE
            else CallAudioState.ROUTE_SPEAKER
        )
    }

    /** Bluetooth bağlı değilse false döner (arayüz bilgi verir). */
    fun toggleBluetooth(): Boolean {
        val s = service ?: return false
        return try {
            if (route == CallAudioState.ROUTE_BLUETOOTH) {
                s.setAudioRoute(CallAudioState.ROUTE_WIRED_OR_EARPIECE)
                true
            } else if (supportedRoutes and CallAudioState.ROUTE_BLUETOOTH != 0) {
                s.setAudioRoute(CallAudioState.ROUTE_BLUETOOTH)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    /** Kayıt düğmesi: yalnızca bağlı (aktif / beklemede) çağrıda çalışır. */
    fun toggleRecording(ctx: Context) = safe {
        if (!recordingEnabled) return@safe
        if (CallRecorder.isRecording) {
            CallRecorder.stop(ctx)
            return@safe
        }
        val p = primary() ?: return@safe
        val st = p.details.state
        if (st != Call.STATE_ACTIVE && st != Call.STATE_HOLDING) return@safe
        recordingCall = p
        CallRecorder.start(ctx, p, parties[p] ?: partyFromDetails(p, null), recordFolderUri, boostCallVolume, recordGainLevel, recordTargetLevel)
    }

    /** Görüşme bitti/değişti: varsa kayıt parçasını kapat, parça sayacını sıfırla. */
    private fun finishRecording() {
        recordingCall = null
        try {
            CallRecorder.stop(appContext, endOfCall = true)
        } catch (e: Exception) {
        }
    }

    fun dtmfStart(c: Char) = safe { primary()?.playDtmfTone(c) }

    fun dtmfStop() = safe { primary()?.stopDtmfTone() }

    fun selectAccount(handle: PhoneAccountHandle) = safe { primary()?.phoneAccountSelected(handle, false) }

    private inline fun safe(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // Çağrı kontrolleri hiçbir koşulda uygulamayı düşürmemeli.
        }
    }

    /** Çağrı ekranını (kilit ekranı üstünde) açar. */
    fun launchCallUi() {
        val ctx = appContext ?: return
        try {
            ctx.startActivity(CallNotifier.callActivityIntent(ctx))
        } catch (e: Exception) {
            // Arka plandan başlatma engellenmiş olabilir; tam ekran bildirim devreye girer.
        }
    }
}
