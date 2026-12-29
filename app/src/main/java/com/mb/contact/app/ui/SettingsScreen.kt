package com.mb.contact.app.ui

import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import com.mb.contact.app.data.FLASH_OFF_MAX
import com.mb.contact.app.data.FLASH_OFF_MIN
import com.mb.contact.app.data.FLASH_ON_MAX
import com.mb.contact.app.data.FLASH_ON_MIN
import com.mb.contact.app.data.FlashRhythm
import com.mb.contact.app.call.CallFlasher
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.border
import com.mb.contact.app.str
import com.mb.contact.app.AppLanguage
import com.mb.contact.app.R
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
import com.mb.contact.app.data.IncomingCallTheme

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
            title = { Text(str(R.string.about), fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                // x.xx = Gradle versionName (BuildConfig.VERSION_NAME); GitHub Actions her derlemede artırır.
                Text(
                    str(R.string.made_by_murat_bostanci_2026, BuildConfig.VERSION_NAME),
                    fontSize = 16.sp,
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { aboutOpen = false }) {
                    Text(str(R.string.ok), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.settings), fontSize = 22.sp, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = str(R.string.back))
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
            SectionLabel(str(R.string.phone_app))
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(
                            enabled = !isDefaultDialer,
                            role = Role.Button,
                            onClickLabel = str(R.string.set_as_default_phone_app),
                            onClick = onRequestDialer
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(str(R.string.default_phone_app), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (isDefaultDialer) str(R.string.on_incoming_and_outgoing_calls)
                            else str(R.string.off_calls_open_on_the),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = if (isDefaultDialer) colors.primary else colors.onSurfaceVariant
                        )
                    }
                    if (!isDefaultDialer) {
                        Text(str(R.string.set), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                    }
                }
            }

            // Canlı önizleme: yalnızca bu üç metin ayarlanan boyutlarda gösterilir.
            SettingsCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(str(R.string.preview_2), fontSize = 13.sp, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        str(R.string.ay_e_y_lmaz),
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
                        str(R.string.call_ahmet),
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

            SectionLabel(str(R.string.text_sizes))
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (sizesOpen) str(R.string.hide_text_sizes) else str(R.string.show_text_sizes),
                            onClick = { sizesOpen = !sizesOpen }
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        str(R.string.contact_name_phone_search_box),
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
                            title = str(R.string.contact_name),
                            value = settings.nameSp,
                            min = AppSettings.NAME_MIN,
                            max = AppSettings.NAME_MAX,
                            onChange = { onChange(settings.copy(nameSp = AppSettings.clampName(it))) }
                        )
                        CardDivider()
                        SizeRow(
                            title = str(R.string.phone_number),
                            value = settings.phoneSp,
                            min = AppSettings.PHONE_MIN,
                            max = AppSettings.PHONE_MAX,
                            onChange = { onChange(settings.copy(phoneSp = AppSettings.clampPhone(it))) }
                        )
                        CardDivider()
                        SizeRow(
                            title = str(R.string.search_box),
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
                                str(R.string.default_x_x, AppSettings.NAME_DEFAULT, AppSettings.PHONE_DEFAULT) +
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
                                Text(str(R.string.reset), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }

            SectionLabel(str(R.string.contact_list))
            SettingsCard {
                SwitchRow(
                    title = str(R.string.phone_number_under_name),
                    subtitle = str(R.string.when_off_the_number_only),
                    checked = settings.showNumberInList,
                    onCheckedChange = { onChange(settings.copy(showNumberInList = it)) }
                )
                CardDivider()
                SwitchRow(
                    title = str(R.string.call_icon_on_the_right),
                    subtitle = str(R.string.tapping_the_green_phone_icon),
                    checked = settings.showCallIcon,
                    onCheckedChange = { onChange(settings.copy(showCallIcon = it)) }
                )
                CardDivider()
                // Kaydırma yalnızca sağdaki ara ikonu kapalıyken kullanılabilir; açıkken kilitli ve pasif.
                SwitchRow(
                    title = str(R.string.swipe_to_call_and_sms),
                    subtitle = if (settings.showCallIcon) str(R.string.turn_off_the_call_icon_first)
                    else str(R.string.swipe_right_to_call_left),
                    checked = settings.swipeToCallSms && !settings.showCallIcon,
                    enabled = !settings.showCallIcon,
                    onCheckedChange = { onChange(settings.copy(swipeToCallSms = it)) }
                )
                CardDivider()
                // Kişi listesindeki avatar sütunu; "Kişileri yönetin > Kişi resimlerini göster" ile aynı kalıcı ayar.
                SwitchRow(
                    title = str(R.string.show_contact_avatar),
                    subtitle = str(R.string.when_off_the_photo_and_colored),
                    checked = settings.showPhoto,
                    onCheckedChange = { onChange(settings.copy(showPhoto = it)) }
                )
            }

            SectionLabel(str(R.string.contact_card))
            SettingsCard {
                SwitchRow(
                    title = str(R.string.hide_whatsapp_section_for_non),
                    subtitle = str(R.string.when_on_contacts_without_whatsapp) +
                        str(R.string.voice_call_or_video_call),
                    checked = settings.hideWhatsAppIfMissing,
                    onCheckedChange = { onChange(settings.copy(hideWhatsAppIfMissing = it)) }
                )
            }

            SectionLabel("Dil / Language")
            SettingsCard {
                listOf(
                    AppLanguage.SYSTEM to str(R.string.system_default),
                    AppLanguage.TURKISH to "Türkçe",
                    AppLanguage.ENGLISH to "English"
                ).forEachIndexed { index, (code, name) ->
                    if (index > 0) CardDivider()
                    ThemeOption(
                        label = name,
                        selected = settings.language == code,
                        onClick = { onChange(settings.copy(language = code)) }
                    )
                }
            }

            SectionLabel(str(R.string.theme))
            SettingsCard {
                ThemeOption(
                    label = str(R.string.dark_true_black_oled),
                    selected = settings.darkTheme,
                    onClick = { onChange(settings.copy(darkTheme = true)) }
                )
                CardDivider()
                ThemeOption(
                    label = str(R.string.light),
                    selected = !settings.darkTheme,
                    onClick = { onChange(settings.copy(darkTheme = false)) }
                )
                CardDivider()
                AccentPicker(
                    selected = AccentColor.fromKey(settings.accent),
                    darkTheme = settings.darkTheme,
                    onSelect = { onChange(settings.copy(accent = it.key)) }
                )
            }

            SectionLabel(str(R.string.answering_calls))
            SettingsCard {
                ThemeOption(
                    label = str(R.string.tap_to_answer_decline),
                    selected = !settings.answerBySwipe,
                    onClick = { onChange(settings.copy(answerBySwipe = false)) }
                )
                CardDivider()
                ThemeOption(
                    label = str(R.string.swipe_to_answer_decline),
                    selected = settings.answerBySwipe,
                    onClick = { onChange(settings.copy(answerBySwipe = true)) }
                )
                CardDivider()
                SwitchRow(
                    title = str(R.string.vibration),
                    subtitle = str(R.string.short_vibration_when_a_call),
                    checked = settings.vibrateOnCall,
                    onCheckedChange = { onChange(settings.copy(vibrateOnCall = it)) }
                )
                CardDivider()
                SwitchRow(
                    title = str(R.string.dial_and_cancel_vibration),
                    subtitle = str(R.string.short_vibration_when_a_call_2),
                    checked = settings.vibrateOnDial,
                    onCheckedChange = { onChange(settings.copy(vibrateOnDial = it)) }
                )
                CardDivider()
                SwitchRow(
                    title = str(R.string.no_pop_up_notification_always),
                    subtitle = str(R.string.when_on_incoming_calls_open),
                    checked = settings.alwaysFullScreenCall,
                    onCheckedChange = { onChange(settings.copy(alwaysFullScreenCall = it)) }
                )
                CardDivider()
                OverlayPermissionRow(enabled = !settings.alwaysFullScreenCall)
                CardDivider()
                DynamicIslandRow(settings, onChange)
            }

            SectionLabel(str(R.string.incoming_call_theme))
            SettingsCard {
                listOf(
                    IncomingCallTheme.DEFAULT to R.string.call_theme_default,
                    IncomingCallTheme.VERTICAL to R.string.call_theme_vertical,
                    IncomingCallTheme.HORIZONTAL to R.string.call_theme_horizontal,
                    IncomingCallTheme.REVERSED to R.string.call_theme_reversed
                ).forEachIndexed { index, (theme, label) ->
                    if (index > 0) CardDivider()
                    ThemeOption(
                        label = str(label),
                        selected = IncomingCallTheme.fromKey(settings.incomingCallTheme) == theme,
                        onClick = { onChange(settings.copy(incomingCallTheme = theme.key)) }
                    )
                }
            }

            // ---- Aramada flaş uyarısı + ritim / zamanlama ----
            val flashContext = LocalContext.current
            val flashScope = rememberCoroutineScope()
            val hasFlash = remember { CallFlasher.hasFlash(flashContext) }
            var flashTesting by remember { mutableStateOf(false) }
            // Ekran terk edilince / uygulama arka plana geçince önizleme kesilir ve flaş söner.
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) CallFlasher.stopPreview()
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    CallFlasher.stopPreview()
                }
            }
            SectionLabel(str(R.string.flash_alert_on_calls))
            SettingsCard {
                SwitchRow(
                    title = str(R.string.flash_alert_on_calls),
                    subtitle = if (hasFlash) str(R.string.flash_alert_summary) else str(R.string.no_flash_on_this_device),
                    checked = settings.flashAlert && hasFlash,
                    enabled = hasFlash,
                    onCheckedChange = {
                        if (!it) CallFlasher.stopPreview()
                        onChange(settings.copy(flashAlert = it))
                    }
                )
                CardDivider()
                SwitchRow(
                    title = str(R.string.flash_only_silent),
                    subtitle = str(R.string.flash_only_silent_summary),
                    checked = settings.flashOnlySilent,
                    enabled = hasFlash && settings.flashAlert,
                    onCheckedChange = { onChange(settings.copy(flashOnlySilent = it)) }
                )
            }
            if (hasFlash && settings.flashAlert) {
                SectionLabel(str(R.string.flash_rhythm))
                SettingsCard {
                    listOf(
                        FlashRhythm.SLOW to R.string.flash_slow,
                        FlashRhythm.BALANCED to R.string.flash_balanced,
                        FlashRhythm.FAST to R.string.flash_fast,
                        FlashRhythm.DOUBLE to R.string.flash_double,
                        FlashRhythm.CUSTOM to R.string.flash_custom
                    ).forEachIndexed { index, (rhythm, label) ->
                        if (index > 0) CardDivider()
                        ThemeOption(
                            label = str(label),
                            selected = FlashRhythm.fromKey(settings.flashRhythm) == rhythm,
                            onClick = { onChange(settings.copy(flashRhythm = rhythm.key)) }
                        )
                    }
                    if (FlashRhythm.fromKey(settings.flashRhythm) == FlashRhythm.CUSTOM) {
                        CardDivider()
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(str(R.string.flash_on_ms, settings.flashOnMs), fontSize = 15.sp)
                            Slider(
                                value = settings.flashOnMs.toFloat(),
                                onValueChange = { onChange(settings.copy(flashOnMs = (it / 10f).roundToInt() * 10)) },
                                valueRange = FLASH_ON_MIN.toFloat()..FLASH_ON_MAX.toFloat()
                            )
                            Text(str(R.string.flash_off_ms, settings.flashOffMs), fontSize = 15.sp)
                            Slider(
                                value = settings.flashOffMs.toFloat(),
                                onValueChange = { onChange(settings.copy(flashOffMs = (it / 50f).roundToInt() * 50)) },
                                valueRange = FLASH_OFF_MIN.toFloat()..FLASH_OFF_MAX.toFloat()
                            )
                        }
                    }
                    CardDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            str(R.string.flash_test_summary),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Button(
                            enabled = !flashTesting,
                            onClick = {
                                flashTesting = true
                                CallFlasher.startPreview(flashContext, FlashRhythm.patternOf(settings)) {
                                    flashScope.launch { flashTesting = false }
                                }
                            }
                        ) {
                            Text(if (flashTesting) str(R.string.flash_testing) else str(R.string.flash_test))
                        }
                    }
                }
            }

            SectionLabel(str(R.string.incoming_call_picture))
            SettingsCard {
                ThemeOption(
                    label = str(R.string.no_avatar),
                    selected = settings.callAvatarMode == CallAvatarMode.OFF,
                    onClick = { onChange(settings.copy(callAvatarMode = CallAvatarMode.OFF)) }
                )
                CardDivider()
                ThemeOption(
                    label = str(R.string.normal),
                    selected = settings.callAvatarMode == CallAvatarMode.NORMAL,
                    onClick = { onChange(settings.copy(callAvatarMode = CallAvatarMode.NORMAL)) }
                )
                CardDivider()
                ThemeOption(
                    label = str(R.string.large),
                    selected = settings.callAvatarMode == CallAvatarMode.LARGE,
                    onClick = { onChange(settings.copy(callAvatarMode = CallAvatarMode.LARGE)) }
                )
            }

            CallRecordingSection(settings = settings, onChange = onChange)

            SectionLabel(str(R.string.call_screens_preview))
            SettingsCard {
                ActionRow(str(R.string.show_incoming_call_screen), onPreviewIncoming)
                CardDivider()
                ActionRow(str(R.string.show_in_call_screen), onPreviewActive)
            }

            SectionLabel(str(R.string.app))
            SettingsCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = str(R.string.open_the_about_window),
                            onClick = { aboutOpen = true }
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(str(R.string.about), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** "Dynamic Island arama adası": açılırken izin yoksa sistemin izin ekranına yönlendirir. */
@Composable
private fun DynamicIslandRow(settings: AppSettings, onChange: (AppSettings) -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) granted = android.provider.Settings.canDrawOverlays(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    SwitchRow(
        title = str(R.string.dynamic_island_title),
        subtitle = str(
            if (settings.dynamicIsland && !granted) R.string.dynamic_island_needs_permission
            else R.string.dynamic_island_subtitle
        ),
        checked = settings.dynamicIsland,
        enabled = !settings.alwaysFullScreenCall,
        onCheckedChange = { on ->
            onChange(settings.copy(dynamicIsland = on))
            if (on && !granted) safely {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + context.packageName)
                    )
                )
            }
        }
    )
}

/** Kayan arama kartı için "Diğer uygulamaların üzerinde göster" izni; dokununca sistem ayarı açılır. */
@Composable
private fun OverlayPermissionRow(enabled: Boolean) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) granted = android.provider.Settings.canDrawOverlays(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    SwitchRow(
        title = str(R.string.overlay_permission_title),
        subtitle = str(R.string.overlay_permission_subtitle),
        checked = granted,
        enabled = enabled,
        onCheckedChange = {
            safely {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + context.packageName)
                    )
                )
            }
        }
    )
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
        else safeToast(context, str(R.string.microphone_permission_denied_call_recording))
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
            safeToast(context, str(R.string.couldn_t_get_write_access))
        }
    }

    SectionLabel(str(R.string.call_recording))
    SettingsCard {
        SwitchRow(
            title = str(R.string.call_recording),
            subtitle = if (settings.callRecording) str(R.string.on_a_record_button_appears)
            else str(R.string.off_no_record_button_on),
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
                        safeToast(context, str(R.string.couldn_t_request_microphone_permission))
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
                    .clickable(role = Role.Button, onClickLabel = str(R.string.open_accessibility_settings)) {
                        if (!CallA11yService.openSettings(context)) safeToast(context, str(R.string.couldn_t_open_accessibility_settings))
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(str(R.string.accessibility_service), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (a11yOn) str(R.string.on_call_audio_can_be)
                        else str(R.string.off_recordings_are_silent_amp0) +
                            str(R.string.rehber_call_recording_turn_on),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = if (a11yOn) colors.primary else colors.error
                    )
                }
                Text(if (a11yOn) str(R.string.on) else str(R.string.turn_on), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.primary)
            }
            if (!a11yOn) {
                CardDivider()
                ActionRow(str(R.string.greyed_out_won_t_turn)) {
                    if (!CallA11yService.openAppInfo(context)) safeToast(context, str(R.string.couldn_t_open_app_info))
                }
            }
            CardDivider()
            SwitchRow(
                title = str(R.string.boost_call_volume_while_recording),
                subtitle = str(R.string.sets_call_volume_to_maximum) +
                    str(R.string.the_other_party_is_clearer),
                checked = settings.boostCallVolume,
                onCheckedChange = { onChange(settings.copy(boostCallVolume = it)) }
            )
            CardDivider()
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
                Text(str(R.string.amplify_incoming_voice), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    str(R.string.automatically_raises_a_quiet_caller),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant
                )
            }
            ThemeOption(str(R.string.off), settings.recordGainLevel == 0) { onChange(settings.copy(recordGainLevel = 0)) }
            ThemeOption(str(R.string.medium_up_to_12_db), settings.recordGainLevel == 1) { onChange(settings.copy(recordGainLevel = 1)) }
            ThemeOption(str(R.string.high_up_to_18_db), settings.recordGainLevel == 2) { onChange(settings.copy(recordGainLevel = 2)) }
            CardDivider()
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
                Text(str(R.string.emphasis_on_quiet_sounds), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                Text(
                    str(R.string.a_higher_target_level_makes) +
                        str(R.string.has_no_effect_when_incoming),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant
                )
            }
            ThemeOption(str(R.string.light_1500), settings.recordTargetLevel == 1500) { onChange(settings.copy(recordTargetLevel = 1500)) }
            ThemeOption(str(R.string.default_1800), settings.recordTargetLevel == 1800) { onChange(settings.copy(recordTargetLevel = 1800)) }
            ThemeOption(str(R.string.strong_2200), settings.recordTargetLevel == 2200) { onChange(settings.copy(recordTargetLevel = 2200)) }
            CardDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(role = Role.Button, onClickLabel = str(R.string.choose_recording_folder)) {
                        try {
                            folderPicker.launch(null)
                        } catch (e: Exception) {
                            safeToast(context, str(R.string.couldn_t_open_the_folder))
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(str(R.string.recording_folder), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (settings.recordFolderUri.isNotBlank()) settings.recordFolderName.ifBlank { str(R.string.selected_folder_2) }
                        else str(R.string.default_x, CallRecorder.DEFAULT_FOLDER_LABEL),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = colors.onSurfaceVariant
                    )
                }
                Text(str(R.string.choose), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = colors.primary)
            }
            if (settings.recordFolderUri.isNotBlank()) {
                CardDivider()
                ActionRow(str(R.string.use_default_folder)) {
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
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .toggleable(value = checked, enabled = enabled, onValueChange = onCheckedChange, role = Role.Switch)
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
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** Vurgu rengi seçimi: üç renkli daire, seçili olanın çevresinde halka ve onay işareti. */
@Composable
private fun AccentPicker(selected: AccentColor, darkTheme: Boolean, onSelect: (AccentColor) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
        Text(str(R.string.accent_color), fontSize = 16.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            listOf(
                AccentColor.GREEN to R.string.accent_green,
                AccentColor.ORANGE to R.string.accent_orange,
                AccentColor.BLUE to R.string.accent_blue
            ).forEach { (accent, label) ->
                val color = accentPalette(accent, darkTheme).primary
                val name = str(label)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .selectable(selected = accent == selected, onClick = { onSelect(accent) }, role = Role.RadioButton)
                        .semantics { contentDescription = name }
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .border(
                                width = if (accent == selected) 3.dp else 1.dp,
                                color = if (accent == selected) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.outline,
                                shape = CircleShape
                            )
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(color),
                        contentAlignment = Alignment.Center
                    ) {
                        if (accent == selected) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.Black.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(name, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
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
        StepButton("−", str(R.string.decrease_x, title), enabled = current > min) { onChange((current - 1).coerceIn(min, max)) }
        Text(
            "$current sp",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(56.dp)
        )
        StepButton("+", str(R.string.increase_x, title), enabled = current < max) { onChange((current + 1).coerceIn(min, max)) }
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
