package com.mb.contact.app.call

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mb.contact.app.data.SettingsRepository
import com.mb.contact.app.data.normalizePhone
import com.mb.contact.app.ui.CallParty
import com.mb.contact.app.ui.relativeDayLabel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
    val accounts: List<AccountChoice> = emptyList(),
    val isRecording: Boolean = false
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
    private var settingsRepo: SettingsRepository? = null
    private var muted = false
    private var route = 0
    private var supportedRoutes = 0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var vibrateEnabled = true
    private var recordCallsEnabled = false
    private var recordFolderUri = ""
    private var recordingActive = false
    private var manualRecording = false
    private var settingsJob: Job? = null

    /** Cevaplanmış (bir kez ACTIVE olmuş) çağrılar: titreşim tekrarını ve "bitti" titreşimini yönetir. */
    private val activated = HashSet<Call>()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            if (state == Call.STATE_ACTIVE && activated.add(call)) vibrate(answered = true)
            refresh()
        }
        override fun onDetailsChanged(call: Call, details: Call.Details) = refresh()
    }

    // ------------------------------------------------------------------ servis yaşam döngüsü

    @Suppress("DEPRECATION")
    fun attach(s: InCallService) {
        service = s
        appContext = s.applicationContext
        val repo = SettingsRepository(s.applicationContext)
        settingsRepo = repo
        // Çağrı ayarları ayarlardan canlı izlenir.
        settingsJob?.cancel()
        settingsJob = scope.launch {
            try {
                repo.settingsFlow.collect { settings ->
                    val prevAutoEnabled = recordCallsEnabled
                    vibrateEnabled = settings.vibrateOnCall
                    recordCallsEnabled = settings.recordCallsEnabled
                    recordFolderUri = settings.recordFolderUri
                    // Otomatik kayıt açıkken kullanıcı ayardan kapatırsa ve manuel başlatılmadıysa kaydı durdur.
                    if (prevAutoEnabled && !recordCallsEnabled && !manualRecording && recordingActive) {
                        stopRecordingAsync()
                    } else if (recordCallsEnabled && ui.phase == CallPhase.ACTIVE && !recordingActive) {
                        syncRecordingState()
                    }
                }
            } catch (_: Exception) {
            }
        }
        onAudioState(s.callAudioState)
    }

    fun detach(s: InCallService) {
        if (service === s) {
            service = null
            manualRecording = false
            stopRecordingAsync()
            ProximityController.stop()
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
        if (call.details.state == Call.STATE_ACTIVE) activated.add(call)
        call.registerCallback(callback)
        parties[call] = partyFromDetails(call, null)
        refresh()
        resolveAsync(call)

        val state = call.details.state
        if (state == Call.STATE_RINGING || state == Call.STATE_DIALING ||
            state == Call.STATE_CONNECTING || state == Call.STATE_SELECT_PHONE_ACCOUNT
        ) {
            launchCallUi()
        }
    }

    fun onCallRemoved(call: Call) {
        try {
            call.unregisterCallback(callback)
        } catch (_: Exception) {
        }
        calls.remove(call)
        if (activated.remove(call)) vibrate(answered = false)
        parties.remove(call)
        lastTexts.remove(call)
        if (calls.isEmpty()) {
            manualRecording = false
            stopRecordingAsync()
        }
        refresh()
    }

    private fun vibrate(answered: Boolean) {
        val ctx = appContext ?: return
        if (!vibrateEnabled) return
        if (answered) CallVibrator.answered(ctx) else CallVibrator.ended(ctx)
    }

    fun toggleRecording() = safe {
        val ctx = appContext ?: return@safe
        if (recordingActive || CallRecorder.isRecording()) {
            manualRecording = false
            stopRecordingAsync()
            return@safe
        }
        if (ui.phase != CallPhase.ACTIVE) return@safe
        val started = CallRecorder.startIfNeeded(
            context = ctx,
            enabled = true,
            partyNumber = ui.party.number
        )
        if (started) {
            manualRecording = true
            recordingActive = true
            updateUiState(primary())
        }
    }

    private fun syncRecordingState() {
        val ctx = appContext ?: return
        if (ui.phase != CallPhase.ACTIVE) {
            if (recordingActive || CallRecorder.isRecording()) {
                manualRecording = false
                stopRecordingAsync()
            }
            return
        }
        if (recordCallsEnabled && !recordingActive && !CallRecorder.isRecording()) {
            val started = CallRecorder.startIfNeeded(
                context = ctx,
                enabled = true,
                partyNumber = ui.party.number
            )
            if (started) {
                recordingActive = true
                updateUiState(primary())
            }
        }
    }

    private fun stopRecordingAsync() {
        manualRecording = false
        if (!recordingActive && !CallRecorder.isRecording()) return
        recordingActive = false
        val ctx = appContext ?: return
        val repo = settingsRepo ?: SettingsRepository(ctx)
        val folderUri = recordFolderUri
        updateUiState(primary())
        scope.launch {
            withContext(Dispatchers.IO) {
                CallRecorder.stopAndSave(ctx, repo, folderUri)
            }
            updateUiState(primary())
        }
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

    private fun updateUiState(p: Call?) {
        try {
            val activeRec = recordingActive || CallRecorder.isRecording()
            if (p == null) {
                ui = CallUiState(isRecording = activeRec)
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
                    accounts = if (phase == CallPhase.SELECT_ACCOUNT) accountChoices() else emptyList(),
                    isRecording = activeRec
                )
            }
            appContext?.let { CallNotifier.update(it, ui) }
        } catch (_: Exception) {
            // arayüz güncellemesi hiçbir koşulda servisi düşürmemeli
        }
    }

    private fun refresh() {
        val p = primary()
        updateUiState(p)
        try {
            syncRecordingState()
        } catch (_: Exception) {
        }
        // Yakınlık sensörü: yalnızca aktif görüşme + hoparlör kapalıyken; aksi halde serbest bırakılır.
        try {
            val ctx = appContext
            if (ctx != null) ProximityController.update(ctx, ui.phase, ui.route) else ProximityController.stop()
        } catch (_: Exception) {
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
            CallParty(number.ifBlank { "Bilinmeyen numara" }, "", null)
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
        } catch (_: Exception) {
            null
        }
    }

    private fun lastCallText(ctx: Context, number: String): String {
        if (number.isBlank()) return "Kayıt yok"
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
                "Kayıt yok"
            } ?: "Kayıt yok"
        } catch (_: Exception) {
            "Kayıt yok"
        }
    }

    @Suppress("MissingPermission")
    private fun accountChoices(): List<AccountChoice> {
        return try {
            val tm = appContext?.getSystemService(TelecomManager::class.java) ?: return emptyList()
            tm.callCapablePhoneAccounts.map { h ->
                AccountChoice(h, tm.getPhoneAccount(h)?.label?.toString() ?: "Hat")
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ------------------------------------------------------------------ Callin.ui eylemleri

    /** Gelen çağrıyı cevapla. */
    fun answer() = safe { primary()?.answer(VideoProfile.STATE_AUDIO_ONLY) }

    /** Gelen çağrıyı reddet. */
    fun decline() = safe { primary()?.reject(false, null) }

    /** Gelen çağrıyı hazır mesajla reddet (SMS gönderilir). */
    fun declineWithMessage(text: String) = safe { primary()?.reject(true, text) }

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
        } catch (_: Exception) {
            false
        }
    }

    fun dtmfStart(c: Char) = safe { primary()?.playDtmfTone(c) }

    fun dtmfStop() = safe { primary()?.stopDtmfTone() }

    fun selectAccount(handle: PhoneAccountHandle) = safe { primary()?.phoneAccountSelected(handle, false) }

    private inline fun safe(block: () -> Unit) {
        try {
            block()
        } catch (_: Exception) {
            // Çağrı kontrolleri hiçbir koşulda uygulamayı düşürmemeli.
        }
    }

    /** Çağrı ekranını (kilit ekranı üstünde) açar. */
    fun launchCallUi() {
        val ctx = appContext ?: return
        try {
            ctx.startActivity(CallNotifier.callActivityIntent(ctx))
        } catch (_: Exception) {
            // Arka plandan başlatma engellenmiş olabilir; tam ekran bildirim devreye girer.
        }
    }
}
