package com.mb.contact.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.mb.contact.app.call.CallVibrator
import com.mb.contact.app.call.DialerRole
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.ui.AppTheme
import com.mb.contact.app.ui.BlockedNumbersScreen
import com.mb.contact.app.ui.CallParty
import com.mb.contact.app.ui.HomeScreen
import com.mb.contact.app.ui.HomeTabs
import com.mb.contact.app.ui.IncomingCallScreen
import com.mb.contact.app.ui.ManageContactsScreen
import com.mb.contact.app.ui.PreviewActiveCallScreen
import com.mb.contact.app.ui.SettingsScreen
import com.mb.contact.app.ui.lastCallLabel
import com.mb.contact.app.ui.sendSms

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    /** Harici DIAL / tel: / CALL_BUTTON isteğinden gelen numara ("" = yalnızca tuş takımını aç). */
    private var pendingDial by mutableStateOf<String?>(null)
    private var isDefaultDialer by mutableStateOf(false)
    private var hasRecordAudioPermission by mutableStateOf(false)

    /** Son rol isteği Ayarlar'daki düğmeden mi geldi? (Reddedilirse sistem ayarlarına yönlendirilir.) */
    private var manualRequest = false

    /** Kayıt açılırken mikrofon izni verilirse kaydı etkinleştirmek için bekleyen ayar kopyası. */
    private var pendingRecordingSettings: AppSettings? = null

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultDialer = DialerRole.isDefault(this)
        if (!isDefaultDialer && manualRequest) openDefaultAppsSettings()
        manualRequest = false
    }

    // Bildirim izni (tam ekran gelen arama bildirimi için) sonrası varsayılan uygulama isteği.
    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { requestDialerRole(manual = false) }

    // Görüşme kaydı için RECORD_AUDIO izni isteme akışı.
    private val recordAudioLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRecordAudioPermission = granted
        val target = pendingRecordingSettings
        pendingRecordingSettings = null
        if (target != null) {
            vm.setSettings(target.copy(recordCallsEnabled = granted))
        }
    }

    // OpenDocumentTree ile kayıt klasörü seçimi ve kalıcı URI izni.
    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(uri, takeFlags)
        } catch (_: Exception) {
        }
        val current = vm.settings.value ?: return@registerForActivityResult
        vm.setSettings(current.copy(recordFolderUri = uri.toString()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // İzinliyse rehber ve çağrı kaydı, ekranlar çizilirken değil arka planda önceden hazırlanır.
        vm.warmUp()
        isDefaultDialer = DialerRole.isDefault(this)
        hasRecordAudioPermission = checkRecordAudioPermission()
        handleDialIntent(intent)
        // Yalnızca ilk açılışta (döndürme vb. yeniden oluşturmada değil) varsayılan uygulama olmayı iste.
        if (savedInstanceState == null && !isDefaultDialer) startDialerSetup()
        setContent {
            val settings by vm.settings.collectAsState()
            settings?.let { s ->
                AppTheme(darkTheme = s.darkTheme) {
                    AppRoot(
                        vm = vm,
                        settings = s,
                        pendingDial = pendingDial,
                        onDialConsumed = { pendingDial = null },
                        isDefaultDialer = isDefaultDialer,
                        onRequestDialer = { requestDialerRole(manual = true) },
                        hasRecordAudioPermission = hasRecordAudioPermission,
                        onApplySettings = { next -> applySettingsWithRecordingCheck(next) },
                        onPickRecordFolder = { openRecordFolderPicker() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDialIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        isDefaultDialer = DialerRole.isDefault(this)
        hasRecordAudioPermission = checkRecordAudioPermission()
    }

    private fun checkRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun applySettingsWithRecordingCheck(next: AppSettings) {
        if (next.recordCallsEnabled && !checkRecordAudioPermission()) {
            pendingRecordingSettings = next
            try {
                recordAudioLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } catch (_: Exception) {
                pendingRecordingSettings = null
                vm.setSettings(next.copy(recordCallsEnabled = false))
            }
            return
        }
        vm.setSettings(next)
    }

    private fun openRecordFolderPicker() {
        try {
            folderPickerLauncher.launch(null)
        } catch (_: Exception) {
        }
    }

    private fun handleDialIntent(intent: Intent?) {
        try {
            when (intent?.action) {
                Intent.ACTION_DIAL, Intent.ACTION_CALL_BUTTON -> {
                    val data = intent.data
                    pendingDial = if (data != null && data.scheme == "tel") {
                        Uri.decode(data.schemeSpecificPart.orEmpty())
                    } else {
                        ""
                    }
                }
            }
        } catch (e: Exception) {
            // bozuk intent uygulamayı düşürmesin
        }
    }

    private fun startDialerSetup() {
        val needsNotifPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsNotifPermission) {
            try {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            } catch (e: Exception) {
                // doğrudan rol isteğine geç
            }
        }
        requestDialerRole(manual = false)
    }

    /** RoleManager.ROLE_DIALER (rol yoksa ACTION_CHANGE_DEFAULT_DIALER) isteği. */
    private fun requestDialerRole(manual: Boolean) {
        manualRequest = manual
        try {
            if (DialerRole.isDefault(this)) {
                isDefaultDialer = true
                manualRequest = false
                return
            }
            val request = DialerRole.requestIntent(this)
            if (request == null) {
                if (manual) openDefaultAppsSettings()
                return
            }
            roleLauncher.launch(request)
        } catch (e: Exception) {
            // Sistem iletişim kutusu açılamadı: elle ayarlamak için sistem ekranına yönlendir.
            manualRequest = false
            if (manual) openDefaultAppsSettings()
        }
    }

    /** Sistem diyaloğu açılmadıysa/reddedildiyse: Ayarlar > Uygulamalar > Varsayılan uygulamalar. */
    private fun openDefaultAppsSettings() {
        try {
            android.widget.Toast.makeText(
                this,
                "Açılan ekranda \"Telefon uygulaması\" seçeneğinden Rehber'i seçin",
                android.widget.Toast.LENGTH_LONG
            ).show()
            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (e: Exception) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            } catch (e2: Exception) {
            }
        }
    }
}

@Composable
private fun AppRoot(
    vm: MainViewModel,
    settings: AppSettings,
    pendingDial: String?,
    onDialConsumed: () -> Unit,
    isDefaultDialer: Boolean,
    onRequestDialer: () -> Unit,
    hasRecordAudioPermission: Boolean,
    onApplySettings: (AppSettings) -> Unit,
    onPickRecordFolder: () -> Unit
) {
    // Ekran yığını: "home" → "settings" | "manage" → "blocked"
    var screen by rememberSaveable { mutableStateOf("home") }
    // HomeTabs: 0 = Son aramalar, 1 = Kişiler (varsayılan), 2 = Tuş takımı
    var tab by rememberSaveable { mutableStateOf(1) }

    val context = LocalContext.current
    // Harici arama isteği gelince ana ekrana dön (HomeScreen tuş takımını açar).
    LaunchedEffect(pendingDial) {
        if (pendingDial != null) screen = "home"
    }
    // Önizleme/test kişisi: rehberdeki ilk numaralı kişi; rehber boşsa örnek kişi.
    val callParty = remember(screen, vm.contacts) {
        val c = vm.contacts.firstOrNull { it.phones.isNotEmpty() }
        if (c != null) CallParty(c.name, c.phones.first().number, c.photoUri)
        else CallParty("Ayşe Yılmaz", "0532 123 45 67")
    }

    // Klasör seçici ve mikrofon izni tetikleyicileri SettingsScreen ile paylaşılabilir.
    val _recordFolderTrigger = onPickRecordFolder
    val _recordAudioState = hasRecordAudioPermission

    when (screen) {
        "settings" -> {
            BackHandler { screen = "home" }
            SettingsScreen(
                settings = settings,
                onChange = onApplySettings,
                onBack = { screen = "home" },
                onPreviewIncoming = { screen = "callIncoming" },
                onPreviewActive = { screen = "callActive" },
                isDefaultDialer = isDefaultDialer,
                onRequestDialer = onRequestDialer
            )
        }
        "callIncoming" -> {
            BackHandler { screen = "settings" }
            IncomingCallScreen(
                party = callParty,
                lastCallText = remember(callParty, vm.calls) { lastCallLabel(vm.calls, callParty.number) },
                settings = settings,
                onAnswer = {
                    if (settings.vibrateOnCall) CallVibrator.answered(context)
                    screen = "callActive"
                },
                onDecline = { screen = "settings" },
                onMessage = { sendSms(context, callParty.number) }
            )
        }
        "callActive" -> {
            BackHandler { screen = "settings" }
            PreviewActiveCallScreen(
                party = callParty,
                settings = settings,
                onHangUp = {
                    if (settings.vibrateOnCall) CallVibrator.ended(context)
                    screen = "settings"
                }
            )
        }
        "manage" -> {
            // Alt görünümler (tekrarlananlar, numarasızlar) kendi geri tuşlarını önce işler.
            BackHandler { screen = "home" }
            ManageContactsScreen(
                vm = vm,
                settings = settings,
                onChange = vm::setSettings,
                onBack = { screen = "home" },
                onOpenBlocked = { screen = "blocked" }
            )
        }
        "blocked" -> {
            BackHandler { screen = "manage" }
            BlockedNumbersScreen(
                vm = vm,
                onBack = { screen = "manage" }
            )
        }
        else -> HomeScreen(
            vm = vm,
            settings = settings,
            tab = tab,
            onTabChange = { tab = it },
            onOpenSettings = { screen = "settings" },
            onOpenManage = {
                tab = HomeTabs.CONTACTS
                screen = "manage"
            },
            initialDial = pendingDial,
            onDialConsumed = onDialConsumed
        )
    }
}
