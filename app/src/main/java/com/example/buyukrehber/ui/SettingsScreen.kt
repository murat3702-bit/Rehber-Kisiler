package com.example.buyukrehber.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.buyukrehber.data.AppSettings
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            // Canlı önizleme: yalnızca bu üç metin ayarlanan boyutlarda gösterilir.
            Surface(
                color = colors.surfaceVariant,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Önizleme", fontSize = 14.sp, color = colors.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Ayşe Yılmaz",
                        fontSize = settings.nameSp.sp,
                        lineHeight = (settings.nameSp * 1.3f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        "0532 123 45 67",
                        fontSize = settings.phoneSp.sp,
                        lineHeight = (settings.phoneSp * 1.35f).sp,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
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

            Spacer(Modifier.height(24.dp))
            SizeControl(
                title = "Kişi adı boyutu",
                value = settings.nameSp,
                default = AppSettings.NAME_DEFAULT,
                onChange = { onChange(settings.copy(nameSp = it)) }
            )

            SectionDivider()
            SizeControl(
                title = "Telefon numarası boyutu",
                value = settings.phoneSp,
                default = AppSettings.PHONE_DEFAULT,
                onChange = { onChange(settings.copy(phoneSp = it)) }
            )

            SectionDivider()
            SizeControl(
                title = "Arama kutusu yazı boyutu",
                value = settings.searchSp,
                default = AppSettings.SEARCH_DEFAULT,
                onChange = { onChange(settings.copy(searchSp = it)) }
            )

            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    onChange(
                        settings.copy(
                            nameSp = AppSettings.NAME_DEFAULT,
                            phoneSp = AppSettings.PHONE_DEFAULT,
                            searchSp = AppSettings.SEARCH_DEFAULT
                        )
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Text("Boyutları varsayılana döndür", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }

            SectionDivider()
            Text("Kişi listesi", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            SwitchRow(
                title = "İsim altında telefon numarasını göster",
                subtitle = "Kapalıyken numara yalnızca kişiye dokununca açılan pencerede görünür.",
                checked = settings.showNumberInList,
                onCheckedChange = { onChange(settings.copy(showNumberInList = it)) }
            )
            SwitchRow(
                title = "Sağ tarafta ara ikonunu göster",
                subtitle = "Yeşil telefon ikonuna dokunmak kişiyi doğrudan arar.",
                checked = settings.showCallIcon,
                onCheckedChange = { onChange(settings.copy(showCallIcon = it)) }
            )

            SectionDivider()
            Text("Tema", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            ThemeOption(
                label = "Koyu (gerçek siyah, OLED)",
                selected = settings.darkTheme,
                onClick = { onChange(settings.copy(darkTheme = true)) }
            )
            ThemeOption(
                label = "Açık",
                selected = !settings.darkTheme,
                onClick = { onChange(settings.copy(darkTheme = false)) }
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    Spacer(Modifier.height(20.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(Modifier.height(20.dp))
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
            .padding(vertical = 8.dp),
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
                fontSize = 14.sp,
                lineHeight = 20.sp,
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
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(16.dp))
        Text(label, fontSize = 16.sp)
    }
}

@Composable
private fun SizeControl(
    title: String,
    value: Int,
    default: Int,
    onChange: (Int) -> Unit
) {
    val min = AppSettings.SIZE_MIN
    val max = AppSettings.SIZE_MAX

    Column(Modifier.fillMaxWidth()) {
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FilledTonalButton(
                onClick = { onChange((value - 1).coerceAtLeast(min)) },
                enabled = value > min
            ) {
                Text("−", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Text("$value sp", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            FilledTonalButton(
                onClick = { onChange((value + 1).coerceAtMost(max)) },
                enabled = value < max
            ) {
                Text("+", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(min, max)) },
            valueRange = min.toFloat()..max.toFloat(),
            steps = max - min - 1
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$min", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "varsayılan $default",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("$max", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
