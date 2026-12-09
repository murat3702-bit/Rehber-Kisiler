package com.mb.contact.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mb.contact.app.MainViewModel
import com.mb.contact.app.data.AppSettings

/**
 * Sekme kimlikleri. Eski kayıtlı değerler (0 = Aramalar, 1 = Kişiler) bozulmasın diye
 * mevcut numaralar korunmuş, Tuş takımı 2 olarak eklenmiştir. Çubuktaki görsel sıra:
 * Tuşlar · Aramalar · Kişiler.
 */
object HomeTabs {
    const val RECENTS = 0
    const val CONTACTS = 1
    const val KEYPAD = 2
}

/**
 * Yüzen kapsül alt çubuğun kapladığı yükseklik (çubuk + alt boşluk + sistem gezinme çubuğu).
 * Listeler ve tuş takımı bunu alt dolgu olarak kullanır; son satırlar çubuğun altında kalmaz.
 */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

/** Kapsül çubuğun kendi yüksekliği (6 + 24 ikon + 2 + 16 yazı + 6) ≈ 58 dp + iç dolgu. */
private val CapsuleBarHeight = 62.dp
private val CapsuleBottomMargin = 12.dp

/**
 * Ana ekran: içerik tam ekran, alt ortada yüzen kapsül gezinme çubuğu
 * (Tuş takımı / Son aramalar / Kişiler). Aktif sekme kapsül içinde ayrı bir hap vurgusuyla belirir.
 */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    settings: AppSettings,
    tab: Int,
    onTabChange: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManage: () -> Unit,
    initialDial: String? = null,
    onDialConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    // Aramalar, tuş takımı ve kişi satırlarındaki doğrudan arama davranışı tek yerde, ortak.
    val directCall = rememberDirectCall()
    // Sekme değişince kaydırma konumu / arama metni / yazılan numara gibi durumlar korunur.
    val stateHolder = rememberSaveableStateHolder()
    // Tuş takımındaki büyüteç: Kişiler sekmesine geçip arama kutusunu açar.
    var pendingContactSearch by rememberSaveable { mutableStateOf(false) }

    // Harici DIAL / tel: / CALL_BUTTON isteği: Tuş takımı sekmesini (numara yazılı) aç.
    LaunchedEffect(initialDial) {
        if (initialDial != null) onTabChange(HomeTabs.KEYPAD)
    }
    // Tuş takımında canlı rehber eşleşmesi için kişiler (izin varsa) arka planda hazır tutulur.
    LaunchedEffect(tab) {
        if (tab == HomeTabs.KEYPAD && contactsGranted(context)) vm.ensureContacts()
    }
    // Tuş takımı / Son aramalar sekmesinde geri: varsayılan Kişiler sekmesine dön.
    BackHandler(enabled = tab != HomeTabs.CONTACTS) { onTabChange(HomeTabs.CONTACTS) }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset: Dp = CapsuleBarHeight + CapsuleBottomMargin + 12.dp + navBottom

    // Kararlı geri çağrılar: kapsül çubuk her içerik değişiminde yeniden çizilmez.
    val selectTab: (Int) -> Unit = remember(onTabChange) { { t: Int -> onTabChange(t) } }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // Scaffold kaldırıldığı için içerik rengi elle verilir: aksi halde LocalContentColor varsayılanı
        // (siyah) kalır ve üstteki ara / ⋮ / + ikonları siyah zeminde görünmez olur.
        CompositionLocalProvider(
            LocalBottomBarInset provides bottomInset,
            LocalContentColor provides colors.onBackground
        ) {
            // Kısa (180 ms) çapraz geçiş: sekmeler arası akıcı ama gecikmesiz.
            Crossfade(
                targetState = tab,
                animationSpec = tween(180),
                label = "homeTab"
            ) { current ->
                stateHolder.SaveableStateProvider(current) {
                    Box(Modifier.fillMaxSize()) {
                        when (current) {
                            HomeTabs.KEYPAD -> DialpadScreen(
                                contacts = vm.phoneContacts,
                                settings = settings,
                                lastDialed = vm.lastDialed,
                                onCall = directCall,
                                onOpenSearch = {
                                    pendingContactSearch = true
                                    onTabChange(HomeTabs.CONTACTS)
                                },
                                onOpenSettings = onOpenSettings,
                                onOpenManage = onOpenManage,
                                initialNumber = initialDial.orEmpty(),
                                onInitialConsumed = onDialConsumed
                            )
                            HomeTabs.RECENTS -> CallsScreen(
                                vm = vm,
                                settings = settings,
                                directCall = directCall
                            )
                            else -> ContactsTab(
                                vm = vm,
                                settings = settings,
                                directCall = directCall,
                                onOpenSettings = onOpenSettings,
                                onOpenManage = onOpenManage,
                                openSearch = pendingContactSearch,
                                onOpenSearchConsumed = { pendingContactSearch = false }
                            )
                        }
                    }
                }
            }
        }

        CapsuleNavBar(
            tab = tab,
            darkTheme = settings.darkTheme,
            onSelect = selectTab,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = CapsuleBottomMargin)
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Yüzen kapsül alt gezinme çubuğu
// ---------------------------------------------------------------------------------------------

private class CapsuleItemDef(val tab: Int, val label: String, val icon: () -> ImageVector)

private val CapsuleItems = listOf(
    CapsuleItemDef(HomeTabs.KEYPAD, "Tuşlar") { AppIcons.CapsuleKeypad },
    CapsuleItemDef(HomeTabs.RECENTS, "Aramalar") { AppIcons.CapsuleRecents },
    CapsuleItemDef(HomeTabs.CONTACTS, "Kişiler") { AppIcons.CapsuleContacts }
)

@Composable
private fun CapsuleNavBar(
    tab: Int,
    darkTheme: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // Koyu/OLED: Samsung tuş takımı çubuğundaki mavimsi koyu gri cam kapsül, ince açık kenar;
    // seçili hap kapsülden bir ton açık (#555B67). (Açık tema değişmedi.)
    val barColor = if (darkTheme) Color(0xFF32363D) else Color(0xFFF1F1F3)
    val borderColor = if (darkTheme) Color(0xFF454951) else Color(0xFFDADADA)
    val pillColor = if (darkTheme) Color(0xFF555B67) else Color(0xFFDCDCE0)
    val shape = RoundedCornerShape(percent = 50)

    Row(
        modifier = modifier
            // Dar ve toplu kapsül: ekran genişliğinin ~%70'i, en fazla 310 dp.
            .fillMaxWidth(0.70f)
            .widthIn(max = 310.dp)
            .height(CapsuleBarHeight)
            .clip(shape)
            .background(barColor)
            .border(1.dp, borderColor, shape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (item in CapsuleItems) {
            val onClick = remember(item.tab, onSelect) { { onSelect(item.tab) } }
            CapsuleItem(
                label = item.label,
                icon = item.icon(),
                selected = tab == item.tab,
                pillColor = pillColor,
                darkTheme = darkTheme,
                onClick = onClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CapsuleItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    pillColor: Color,
    darkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    // Koyu temada resimdeki renkler: seçili beyaz, seçili olmayan açık gri (#C7CACF).
    val activeColor = if (darkTheme) Color.White else colors.onSurface
    val inactiveColor = if (darkTheme) Color(0xFFC7CACF) else colors.onSurfaceVariant
    val bg by animateColorAsState(
        targetValue = if (selected) pillColor else Color.Transparent,
        animationSpec = tween(200),
        label = "capsulePill"
    )
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            // Parlak ripple yok (OLED); geri bildirim hap vurgusunun kendisi.
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClickLabel = label,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) activeColor else inactiveColor,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            softWrap = false,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) activeColor else inactiveColor
        )
    }
}
