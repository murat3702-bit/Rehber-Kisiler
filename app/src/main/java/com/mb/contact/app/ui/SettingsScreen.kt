package com.mb.contact.app.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    onPreviewIncoming: () -> Unit = {},
    onPreviewActive: () -> Unit = {},
    isDefaultDialer: Boolean = false,
    onRequestDialer: () -> Unit = {},
    onPickRecordFolder: () -> Unit = {}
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
                    title = "Aramalarda kişi resmini göster",
                    subtitle = "Gelen arama ve konuşma ekranında rehberde kayıtlı resim gösterilir.",
                    checked = settings.showPhotoInCalls,
                    onCheckedChange = { onChange(settings.copy(showPhotoInCalls = it)) }
                )
            }

            SectionLabel("Görüşme kaydı")
            SettingsCard {
                SwitchRow(
                    title = "Görüşmeleri otomatik kaydet",
                    subtitle = "Aktif görüşmeler başladığında mikrofon üzerinden .m4a kaydı alır.",
                    checked = settings.recordCallsEnabled,
                    onCheckedChange = { onChange(settings.copy(recordCallsEnabled = it)) }
                )
                CardDivider()
                val folderSummary = rememberFolderLabel(settings.recordFolderUri)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Kayıt klasörü seç",
                            onClick = onPickRecordFolder
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Kayıt klasörü", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            folderSummary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = if (settings.recordFolderUri.isNotBlank()) colors.primary else colors.onSurfaceVariant
                        )
                    }
                    Text("Seç", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                }
            }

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

private fun rememberFolderLabel(uriString: String): String {
    if (uriString.isBlank()) return "Seçilmedi (uygulama içi yedek)"
    return try {
        val decoded = Uri.decode(uriString)
        val lastSegment = decoded.substringAfterLast('/').substringAfterLast(':')
        lastSegment.ifBlank { decoded }
    } catch (_: Exception) {
        uriString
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
- Tek satır: solda ayar adı ve aralığı (ör. "14–24 sp"), sağda kompakt − değer + kontrolü (1'er adım).
- Değer her zaman [min]–[max] içinde tutulur.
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
