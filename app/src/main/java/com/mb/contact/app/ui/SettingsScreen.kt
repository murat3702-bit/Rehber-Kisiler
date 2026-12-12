package com.mb.contact.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mb.contact.app.call.CallA11yService
import com.mb.contact.app.call.CallRecorder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mb.contact.app.BuildConfig
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.CallAvatarMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    onPreviewIncoming: () -> Unit = {},
    onPreviewActive: () -> Unit = {},
    isDefaultDialer: Boolean = false,
    onRequestDialer: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    var aboutOpen by rememberSaveable { mutableStateOf(false) }

    if (aboutOpen) {
        AlertDialog(
            onDismissRequest = { aboutOpen = false },
            containerColor = colors.surfaceContainerLow,
            titleContentColor = colors.onSurface,
            textContentColor = colors.onSurface,
            title = { Text("Hakkında", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                // x.xx = Gradle versionName (BuildConfig.VERSION_NAME); GitHub Actions her derlemede artırır.
                Text(
                    "Yapım Murat BOSTANCI ® 2026 Vers. ${BuildConfig.VERSION_NAME}",
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { aboutOpen = false }) {
                    Text("Tamam", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Ayarlar", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onBackground,
                    navigationIconContentColor = colors.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            SectionLabel("Telefon uygulaması")
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(
                            enabled = !isDefaultDialer,
                            role = Role.Button,
                            onClickLabel = "Varsayılan telefon uygulaması yap",
                            onClick = onRequestDialer
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Varsayılan telefon uygulaması", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (isDefaultDialer) "Açık: gelen ve giden aramalar bu uygulamada açılır."
                            else "Kapalı: aramalar telefonun kendi ekranında açılıyor. Bu uygulamayı varsayılan yapmak için dokunun.",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = if (isDefaultDialer) colors.primary else colors.onSurfaceVariant
                        )
                    }
                    if (!isDefaultDialer) {
                        Text("Yap", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                    }
                }
            }

            // Canlı önizleme: yalnızca bu üç metin ayarlanan boyutlarda gösterilir.
            SettingsCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text("Önizleme", fontSize = 13.sp, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Ayşe Yılmaz",
                        fontSize = settings.nameSp.sp,
                        lineHeight = (settings.nameSp * 1.3f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "0532 123 45 67",
                        fontSize = settings.phoneSp.sp,
                        lineHeight = (settings.phoneSp * 1.35f).sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Ara: Ahmet",
                        fontSize = settings.searchSp.sp,
                        lineHeight = (settings.searchSp * 1.3f).sp,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Yazı boyutları: varsayılan KAPALI akordiyon; başlık satırı özet değeri gösterir.
            var sizesOpen by rememberSaveable { mutableStateOf(false) }
            val arrowRotation by animateFloatAsState(if (sizesOpen) 180f else 0f, label = "sizesArrow")

            SectionLabel("Yazı boyutları")
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (sizesOpen) "Yazı boyutlarını kapat" else "Yazı boyutlarını aç",
                            onClick = { sizesOpen = !sizesOpen }
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Kişi adı · Telefon · Arama kutusu",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${settings.nameSp} / ${settings.phoneSp} / ${settings.searchSp} sp",
                        fontSize = 14.sp,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        AppIcons.ExpandMore,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.rotate(arrowRotation)
                    )
                }

                AnimatedVisibility(
                    visible = sizesOpen,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        CardDivider()
                        SizeRow(
                            title = "Kişi adı",
                            value = settings.nameSp,
                            min = AppSettings.NAME_MIN,
                            max = AppSettings.NAME_MAX,
                            onChange = { onChange(settings.copy(nameSp = AppSettings.clampName(it))) }
                        )
                        CardDivider()
                        SizeRow(
                            title = "Telefon numarası",
                            value = settings.phoneSp,
                            min = AppSettings.PHONE_MIN,
                            max = AppSettings.PHONE_MAX,
                            onChange = { onChange(settings.copy(phoneSp = AppSettings.clampPhone(it))) }
                        )
                        CardDivider()
                        SizeRow(
                            title = "Arama kutusu",
                            value = settings.searchSp,
                            min = AppSettings.SEARCH_MIN,
                            max = AppSettings.SEARCH_MAX,
                            onChange = { onChange(settings.copy(searchSp = AppSettings.clampSearch(it))) }
                        )
                        CardDivider()
                        // Aralık ve varsayılanlar tek satırda; sıfırlama aynı satırın sağında.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Varsayılan ${AppSettings.NAME_DEFAULT} / ${AppSettings.PHONE_DEFAULT} / " +
                                    "${AppSettings.SEARCH_DEFAULT} sp",
                                fontSize = 13.sp,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    onChange(
                                        settings.copy(
                                            nameSp = AppSettings.NAME_DEFAULT,
                                            phoneSp = AppSettings.PHONE_DEFAULT,
                                            searchSp = AppSettings.SEARCH_DEFAULT
                                        )
                                    )
                                }
                            ) {
                                Text("Sıfırla", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            SectionLabel("Kişi listesi")
            SettingsCard {
                SwitchRow(
                    title = "İsim altında telefon numarası",
                    subtitle = "Kapalıyken numara yalnızca kişiye dokununca açılan pencerede görünür.",
                    checked = settings.showNumberInList,
                    onCheckedChange = { onChange(settings.copy(showNumberInList = it)) }
                )
                CardDivider()
                SwitchRow(
                    title = "Sağda ara ikonu",
                    subtitle = "Yeşil telefon ikonuna dokunmak kişiyi doğrudan arar.",
                    checked = settings.showCallIcon,
                    onCheckedChange = { onChange(settings.copy(showCallIcon = it)) }
                )
            }

            SectionLabel("Kişi kartı")
            SettingsCard {
                SwitchRow(
                    title = "WhatsApp'ta kayıtlı olmayanlarda WhatsApp bölümünü gizle",
                    subtitle = "Açıkken WhatsApp hesabı bulunmayan kişilerde (sabit hat vb.) Mesaj gönder, " +
                        "Sesli ara ve Görüntülü ara seçenekleri gösterilmez.",
                    checked = settings.hideWhatsAppIfMissing,
                    onCheckedChange = { onChange(settings.copy(hideWhatsAppIfMissing = it)) }
                )
            }

            SectionLabel("Tema")
            SettingsCard {
                ThemeOption(
                    label = "Koyu (gerçek siyah, OLED)",
                    selected = settings.darkTheme,
                    onClick = { onChange(settings.copy(darkTheme = true)) }
                )
                CardDivider()
                ThemeOption(
                    label = "Açık",
                    selected = !settings.darkTheme,
                    onClick = { onChange(settings.copy(darkTheme = false)) }
                )
            }

            SectionLabel("Çağrı cevaplama")
            SettingsCard {
                ThemeOption(
                    label = "Dokunarak cevapla / reddet",
                    selected = !settings.answerBySwipe,
                    onClick = { onChange(settings.copy(answerBySwipe = false)) }
                )
                CardDivider()
                ThemeOption(
                    label = "Kaydırarak cevapla / reddet",
                    selected = settings.answerBySwipe,
                    onClick = { onChange(settings.copy(answerBySwipe = true)) }
                )
                CardDivider()
                SwitchRow(
                    title = "Titreşim",
                    subtitle = "Görüşme cevaplandığında ve görüşme bittiğinde kısa titreşim verir.",
                    checked = settings.vibrateOnCall,
                    onCheckedChange = { onChange(settings.copy(vibrateOnCall = it)) }
                )
                CardDivider()
                SwitchRow(
                    title = "Arama ve iptal titreşimi",
                    subtitle = "Arama başlatıldığında ve bağlanmadan iptal edildiğinde kısa titreşim verir.",
                    checked = settings.vibrateOnDial,
                    onCheckedChange = { onChange(settings.copy(vibrateOnDial = it)) }
                )
                CardDivider()
                SwitchRow(
                    title = "Kayan bildirimi kapat (her zaman tam ekran arama)",
                    subtitle = "Açıkken gelen aramada üstten kayan bildirim çıkmaz; ekran açık veya kilitli olsun, doğrudan tam ekran arama açılır.",
                    checked = settings.alwaysFullScreenCall,
                    onCheckedChange = { onChange(settings.copy(alwaysFullScreenCall = it)) }
                )
            }

            SectionLabel("Gelen arama kişi resmi")
            SettingsCard {
                ThemeOption(
                    label = "Avatar Yok",
                    selected = settings.callAvatarMode == CallAvatarMode.OFF,
                    onClick = { onChange(settings.copy(callAvatarMode = CallAvatarMode.OFF)) }
                )
                CardDivider()
                ThemeOption(
                    label = "Normal",
                    selected = settings.callAvatarMode == CallAvatarMode.NORMAL,
                    onClick = { onChange(settings.copy(callAvatarMode = CallAvatarMode.NORMAL)) }
                )
                CardDivider()
                ThemeOption(
                    label = "Büyük",
                    selected = settings.callAvatarMode == CallAvatarMode.LARGE,
                    onClick = { onChange(settings.copy(callAvatarMode = CallAvatarMode.LARGE)) }
                )
            }

            CallRecordingSection(settings = settings, onChange = onChange)

            SectionLabel("Arama ekranları (önizleme)")
            SettingsCard {
                ActionRow("Gelen arama ekranını göster", onPreviewIncoming)
                CardDivider()
                ActionRow("Konuşma ekranını göster", onPreviewActive)
            }

            SectionLabel("Uygulama")
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Hakkında penceresini aç",
                            onClick = { aboutOpen = true }
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Hakkında", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/**
 * Ayarlar > Görüşme kaydı: Aktif/Pasif, Erişilebilirlik hizmeti durumu (amp0 engeli), çağrı sesini artır
 * ve kayıt klasörü seçimi. Tüm değerler DataStore'da kalıcıdır.
 */
@Composable
private fun CallRecordingSection(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var a11yOn by remember { mutableStateOf(CallA11yService.isEnabled(context)) }

    // Kullanıcı sistem ayarlarından dönünce hizmet durumunu tazele.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) a11yOn = CallA11yService.isEnabled(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onChange(settings.copy(callRecording = true))
        else safeToast(context, "Mikrofon izni verilmedi; görüşme kaydı Pasif kaldı")
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            onChange(
                settings.copy(recordFolderUri = uri.toString(), recordFolderName = CallRecorder.folderLabel(uri))
            )
        } catch (e: Exception) {
            safeToast(context, "Bu klasöre yazma izni alınamadı; varsayılan klasör kullanılacak")
        }
    }

    SectionLabel("Görüşme kaydı")
    SettingsCard {
        SwitchRow(
            title = "Görüşme kaydı",
            subtitle = if (settings.callRecording) "Aktif: konuşma ekranında Kaydet düğmesi görünür."
            else "Pasif: konuşma ekranında kayıt düğmesi gösterilmez.",
            checked = settings.callRecording,
            onCheckedChange = { on ->
                if (!on) {
                    onChange(settings.copy(callRecording = false))
                } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    onChange(settings.copy(callRecording = true))
                } else {
                    try {
                        micPermission.launch(Manifest.permission.RECORD_AUDIO)
                    } catch (e: Exception) {
                        safeToast(context, "Mikrofon izni istenemedi")
                    }
                }
            }
        )
        if (settings.callRecording) {
            CardDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(role = Role.Button, onClickLabel = "Erişilebilirlik ayarlarını aç") {
                        if (!CallA11yService.openSettings(context)) safeToast(context, "Erişilebilirlik ayarları açılamadı")
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Erişilebilirlik hizmeti", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (a11yOn) "Açık: çağrı sırasında kayıt sesi alınabilir."
                        else "Kapalı: kayıt sessiz (amp0) olur. Dokunun > Yüklü uygulamalar > " +
                            "\"Rehber görüşme kaydı\" > Aç.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = if (a11yOn) colors.primary else colors.error
                    )
                }
                Text(if (a11yOn) "Açık" else "Aç", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.primary)
            }
            if (!a11yOn) {
                CardDivider()
                ActionRow("Gri / açılmıyorsa: Uygulama bilgisi > ⋮ > Kısıtlanmış ayarlara izin ver") {
                    if (!CallA11yService.openAppInfo(context)) safeToast(context, "Uygulama bilgisi açılamadı")
                }
            }
            CardDivider()
            SwitchRow(
                title = "Kayıtta çağrı sesini artır",
                subtitle = "Kayıt sürerken görüşme sesini en yükseğe alır, bitince eski seviyeye döner. " +
                    "Karşı tarafın sesi kayıtta daha belirgin olur.",
                checked = settings.boostCallVolume,
                onCheckedChange = { onChange(settings.copy(boostCallVolume = it)) }
            )
            CardDivider()
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
                Text("Gelen sesi güçlendir", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Kayıtta kısık kalan karşı tarafın sesini otomatik yükseltir; yüksek sesleri kırpmadan sınırlar.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant
                )
            }
            ThemeOption("Kapalı", settings.recordGainLevel == 0) { onChange(settings.copy(recordGainLevel = 0)) }
            ThemeOption("Orta (+12 dB'e kadar)", settings.recordGainLevel == 1) { onChange(settings.copy(recordGainLevel = 1)) }
            ThemeOption("Yüksek (+18 dB'e kadar)", settings.recordGainLevel == 2) { onChange(settings.copy(recordGainLevel = 2)) }
            CardDivider()
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
                Text("Kısık sesleri öne çıkarma", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Hedef seviye yükseldikçe kısık sesler biraz daha belirgin olur; yüksek sesler değişmez. " +
                        "Gelen ses güçlendirme Kapalı iken etkisizdir.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant
                )
            }
            ThemeOption("Hafif (1500)", settings.recordTargetLevel == 1500) { onChange(settings.copy(recordTargetLevel = 1500)) }
            ThemeOption("Varsayılan (1800)", settings.recordTargetLevel == 1800) { onChange(settings.copy(recordTargetLevel = 1800)) }
            ThemeOption("Belirgin (2200)", settings.recordTargetLevel == 2200) { onChange(settings.copy(recordTargetLevel = 2200)) }
            CardDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(role = Role.Button, onClickLabel = "Kayıt klasörünü seç") {
                        try {
                            folderPicker.launch(null)
                        } catch (e: Exception) {
                            safeToast(context, "Klasör seçici açılamadı")
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Kayıt klasörü", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (settings.recordFolderUri.isNotBlank()) settings.recordFolderName.ifBlank { "Seçili klasör" }
                        else "Varsayılan: ${CallRecorder.DEFAULT_FOLDER_LABEL}",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = colors.onSurfaceVariant
                    )
                }
                Text("Seç", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.primary)
            }
            if (settings.recordFolderUri.isNotBlank()) {
                CardDivider()
                ActionRow("Varsayılan klasöre dön") {
                    try {
                        context.contentResolver.releasePersistableUriPermission(
                            android.net.Uri.parse(settings.recordFolderUri),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                    } catch (_: Exception) {
                    }
                    onChange(settings.copy(recordFolderUri = "", recordFolderName = ""))
                }
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClickLabel = title, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

/** Koyu temada #121212 olan (surfaceContainerLow) ortak kart yüzeyi. */
@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
    )
}

@Composable
private fun CardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Switch)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp)
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ThemeOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 16.sp)
    }
}

/**
 * Tek satır: solda ayar adı ve aralığı (ör. "14–24 sp"), sağda kompakt − değer + kontrolü (1'er adım).
 * Değer her zaman [min]–[max] içinde tutulur.
 */
@Composable
private fun SizeRow(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
) {
    val current = value.coerceIn(min, max)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "$min–$max sp",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        StepButton("−", "$title küçült", enabled = current > min) { onChange((current - 1).coerceIn(min, max)) }
        Text(
            "$current sp",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(56.dp)
        )
        StepButton("+", "$title büyüt", enabled = current < max) { onChange((current + 1).coerceIn(min, max)) }
    }
}

@Composable
private fun StepButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHighest)
            .clickable(enabled = enabled, onClickLabel = description, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            symbol,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = if (enabled) colors.onSurface else colors.outline
        )
    }
}
