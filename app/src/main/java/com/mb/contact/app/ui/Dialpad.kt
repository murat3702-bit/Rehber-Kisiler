package com.mb.contact.app.ui

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.Contact
import com.mb.contact.app.data.PhoneNumber
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** Dialpad FAB'ı ve arama düğmesi için yeşil. */
val DialGreen = Color(0xFF34C759)

@Immutable
private class DialKeyDef(val digit: String, val letters: String, val voicemail: Boolean = false)

/** Arama düğmesi yeşili (referans tuş takımı). */
private val DialpadCallGreen = Color(0xFF2EAA4F)

private val DialKeys = listOf(
    DialKeyDef("1", "", voicemail = true), DialKeyDef("2", "ABC"), DialKeyDef("3", "DEF"),
    DialKeyDef("4", "GHI"), DialKeyDef("5", "JKL"), DialKeyDef("6", "MNO"),
    DialKeyDef("7", "PQRS"), DialKeyDef("8", "TUV"), DialKeyDef("9", "WXYZ"),
    DialKeyDef("*", ""), DialKeyDef("0", "+"), DialKeyDef("#", "")
)

private val DialKeyRows: List<List<DialKeyDef>> = DialKeys.chunked(3)

// ---------------------------------------------------------------------------------------------
// DTMF tuş sesi: tek ToneGenerator, ilk tuşta tembelce açılır, kapanışta / ekran durunca release()
// ---------------------------------------------------------------------------------------------

private class DialTone {
    private var generator: ToneGenerator? = null

    fun play(key: String) {
        val tone = when (key) {
            "0" -> ToneGenerator.TONE_DTMF_0
            "1" -> ToneGenerator.TONE_DTMF_1
            "2" -> ToneGenerator.TONE_DTMF_2
            "3" -> ToneGenerator.TONE_DTMF_3
            "4" -> ToneGenerator.TONE_DTMF_4
            "5" -> ToneGenerator.TONE_DTMF_5
            "6" -> ToneGenerator.TONE_DTMF_6
            "7" -> ToneGenerator.TONE_DTMF_7
            "8" -> ToneGenerator.TONE_DTMF_8
            "9" -> ToneGenerator.TONE_DTMF_9
            "*" -> ToneGenerator.TONE_DTMF_S
            "#" -> ToneGenerator.TONE_DTMF_P
            else -> return
        }
        var g = generator
        if (g == null) {
            g = try {
                ToneGenerator(AudioManager.STREAM_DTMF, 80)
            } catch (e: RuntimeException) {
                null
            }
            generator = g
        }
        g?.startTone(tone, 120)
    }

    fun release() {
        generator?.release()
        generator = null
    }
}

private fun Context.findComponentActivity(): ComponentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

// ---------------------------------------------------------------------------------------------
// Anlık rehber filtreleme: numara içinde geçen rakamlar veya isimde T9 (tuş harfleri) eşleşmesi
// ---------------------------------------------------------------------------------------------

@Immutable
private class DialMatch(val contact: Contact, val phone: PhoneNumber) {
    val key: String = contact.key + "|" + phone.digits
}

/** Önceden hazırlanmış alanlarla (pureDigits, t9Words) hafif eşleştirme; en fazla 50 sonuç. */
private fun dialpadMatches(contacts: List<Contact>, typed: String): List<DialMatch> {
    val q = typed.filter { it.isDigit() }
    if (q.isEmpty()) return emptyList()
    val qNoZero = if (q.length > 1 && q.startsWith("0")) q.drop(1) else null

    val result = ArrayList<DialMatch>()
    for (c in contacts) {
        var numberHit = false
        for (p in c.phones) {
            val d = p.pureDigits
            if (d.contains(q) || (qNoZero != null && d.contains(qNoZero))) {
                result += DialMatch(c, p)
                numberHit = true
            }
        }
        if (!numberHit && q.length >= 2 && c.t9Words.any { it.startsWith(q) }) {
            result += DialMatch(c, c.phones.first())
        }
        if (result.size >= 50) break
    }
    return result
}

// ---------------------------------------------------------------------------------------------
// Tuş takımı alt sayfası
// ---------------------------------------------------------------------------------------------

/**
 * Tuş takımı sekmesi (referans Samsung düzeni): üst sağda arama ve menü ikonları, yukarıda
 * eşleşmeler + numara, ortada 4×3 tuşlar (harf / sesli mesaj detaylarıyla), altında yeşil arama
 * düğmesi. En alttaki yüzen kapsül çubuk HomeScreen'dedir; bu ekran onun yüksekliği kadar
 * ([LocalBottomBarInset]) alt boşluk bırakır. Yalnızca eşleşme listesi kendi alanında uzar/kısalır.
 */
@Composable
fun DialpadScreen(
    contacts: List<Contact>,
    settings: AppSettings,
    lastDialed: String?,
    onCall: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManage: () -> Unit,
    initialNumber: String = "",
    onInitialConsumed: () -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    // Yazılan numara yalnızca bu state'te tutulur. DialpadScreen'in kendisi onu bileşim sırasında
    // OKUMAZ: yalnızca numara alanı, eşleşme listesi ve silme tuşu okur. Böylece her tuşta yalnızca
    // o küçük parçalar yeniden çizilir; tuş takımı, üst/alt satırlar yanıp sönmez.
    val typedState = rememberSaveable { mutableStateOf(initialNumber) }

    // Harici DIAL / tel: isteği sekme zaten açıkken gelirse de numara yazılır, sonra tüketilir.
    LaunchedEffect(initialNumber) {
        if (initialNumber.isNotEmpty()) {
            typedState.value = initialNumber
            onInitialConsumed()
        }
    }

    // Tuş basımı anında ekrana yansır; rehber eşleşmesi Default dispatcher'da hesaplanır,
    // yeni tuş gelince önceki hesap iptal edilir (collectLatest). Sonuç gelene dek önceki liste kalır.
    val matchesState = remember { mutableStateOf(MatchResult("", emptyList())) }
    LaunchedEffect(contacts) {
        snapshotFlow { typedState.value }.collectLatest { typed ->
            matchesState.value = if (typed.isEmpty()) {
                MatchResult("", emptyList())
            } else {
                MatchResult(typed, withContext(Dispatchers.Default) { dialpadMatches(contacts, typed) })
            }
        }
    }

    // DTMF sesi: tek ToneGenerator; sekme kapanınca veya uygulama durunca release() edilir,
    // sonraki tuşta yeniden tembelce açılır.
    val context = LocalContext.current
    val tone = remember { DialTone() }
    DisposableEffect(tone, context) {
        val lifecycle = context.findComponentActivity()?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) tone.release()
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            tone.release()
        }
    }

    // Kararlı (remember'lı) geri çağrılar: tuşlar her basışta yeniden çizilmez.
    val press = remember(haptic, tone) {
        { ch: String ->
            tone.play(ch)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (typedState.value.length < 40) typedState.value = typedState.value + ch
        }
    }
    val pressPlus = remember(haptic) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            if (typedState.value.length < 40) typedState.value = typedState.value + "+"
        }
    }
    val deleteOne = remember(haptic) {
        {
            if (typedState.value.isNotEmpty()) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                typedState.value = typedState.value.dropLast(1)
            }
        }
    }
    val deleteAll = remember(haptic) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            typedState.value = ""
        }
    }
    // Arama başlatılır (ACTION_CALL; izin yoksa izin istenir, reddedilirse ACTION_DIAL yedeği),
    // ardından numara alanı temizlenir. Sekme açık kalır.
    val callNumber: (String) -> Unit = remember(onCall) {
        { number: String ->
            if (number.isNotBlank()) {
                onCall(number)
                typedState.value = ""
            }
        }
    }

    // Numara yazılıyken sistem geri tuşu önce numarayı temizler; boşken HomeScreen işler.
    // derivedStateOf: ekran yalnızca "boş ↔ dolu" geçişinde yeniden değerlendirilir, her tuşta değil.
    val hasTyped by remember { derivedStateOf { typedState.value.isNotEmpty() } }
    BackHandler(enabled = hasTyped) { typedState.value = "" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // Üst sağ: arama (Kişiler'de arar) ve menü / ayarlar
        DialpadTopBar(
            onOpenSearch = onOpenSearch,
            onOpenSettings = onOpenSettings,
            onOpenManage = onOpenManage
        )

        // Üst alan: esnek; eşleşmeler + numara alt kenara (tuşların hemen üstüne) hizalı
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(Modifier.fillMaxWidth()) {
                DialMatches(
                    typedState = typedState,
                    matchesState = matchesState,
                    settings = settings,
                    onCall = callNumber
                )
                DialNumberDisplay(typedState = typedState, phoneSp = settings.phoneSp)
            }
        }

        // 4×3 tuş takımı + arama satırı (sabit boyut)
        Column(Modifier.padding(horizontal = 20.dp)) {
            DialKeypad(onDigit = press, onZeroLongPress = pressPlus)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(DialpadCallGreen)
                        .clickable(role = Role.Button, onClickLabel = str(R.string.call_2)) {
                            val typed = typedState.value
                            if (typed.isEmpty()) {
                                // Boşken son aranan numarayı getirir (stok çeviriciler gibi).
                                typedState.value = lastDialed.orEmpty()
                            } else {
                                callNumber(typed)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Call,
                        contentDescription = str(R.string.call_2),
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
                // Geri silme: arama ikonunun sağında (yalnızca numara yazılıyken görünür)
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    BackspaceKey(typedState = typedState, onDelete = deleteOne, onClear = deleteAll)
                }
            }
        }

        // Yüzen kapsül alt çubuğun altında kalmamak için boşluk
        Spacer(Modifier.height(LocalBottomBarInset.current))
    }
}

/** Tuş takımı üst çubuğu: sağda arama (büyüteç) ve ⋮ menü (Ayarlar, Kişileri yönetin, Engelle). */
@Composable
private fun DialpadTopBar(
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManage: () -> Unit
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(end = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onOpenSearch) {
            Icon(Icons.Rounded.Search, contentDescription = str(R.string.search_contacts))
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = str(R.string.more_options))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(str(R.string.block_and_filter), fontSize = 16.sp) },
                    onClick = {
                        menuOpen = false
                        openBlockedNumbers(context)
                    }
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.manage_contacts), fontSize = 16.sp) },
                    onClick = {
                        menuOpen = false
                        onOpenManage()
                    }
                )
                DropdownMenuItem(
                    text = { Text(str(R.string.settings), fontSize = 16.sp) },
                    onClick = {
                        menuOpen = false
                        onOpenSettings()
                    }
                )
            }
        }
    }
}

/** Eşleşme sonucu ve hangi numara için hesaplandığı. */
@Immutable
private class MatchResult(val forTyped: String, val matches: List<DialMatch>)

/** Yazılan numara: typed yalnızca burada okunur (her tuşta yalnızca bu alan güncellenir). */
@Composable
private fun DialNumberDisplay(typedState: State<String>, phoneSp: Int) {
    val colors = MaterialTheme.colorScheme
    val typed = typedState.value
    val size = if (typed.isEmpty()) phoneSp else maxOf(phoneSp, 40)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = typed,
            fontSize = size.sp,
            lineHeight = (size * 1.3f).sp,
            fontWeight = if (typed.isEmpty()) FontWeight.Normal else FontWeight.Light,
            color = if (typed.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Eşleşme alanı: SABİT YÜKSEKLİK YOK. Eşleşme yokken 0 dp (kompakt); 1, 2, 3... kişi geldikçe
 * içeriği kadar uzar (animateContentSize), kalan alan bitince (üst güvenlik sınırı) liste kayar.
 * weight(1f, fill = false): alan içeriğinden büyük olmaz, ama kalan yükseklikle de sınırlanır.
 */
@Composable
private fun ColumnScope.DialMatches(
    typedState: State<String>,
    matchesState: State<MatchResult>,
    settings: AppSettings,
    onCall: (String) -> Unit
) {
    Column(
        Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
            .animateContentSize()
    ) {
        val typed = typedState.value
        if (typed.isNotEmpty()) {
            MatchList(typed, matchesState.value, settings, onCall)
        }
    }
}

@Composable
private fun ColumnScope.MatchList(
    typed: String,
    result: MatchResult,
    settings: AppSettings,
    onCall: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    if (result.matches.isEmpty() && result.forTyped == typed) {
        Text(
            str(R.string.no_matching_contact),
            fontSize = 14.sp,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 8.dp)
        )
    } else if (result.matches.isNotEmpty()) {
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
        ) {
            items(result.matches, key = { it.key }) { m ->
                DialMatchRow(
                    match = m,
                    settings = settings,
                    onClick = { onCall(m.phone.digits) }
                )
            }
        }
    }
    HorizontalDivider(color = colors.outlineVariant)
}

/**
 * Geri silme tuşu: hiçbir basma efekti yok (ripple yok, gri/beyaz daire yok, arkaplan değişmez).
 * Dokunma hissi yalnızca hafif titreşimle verilir.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BackspaceKey(
    typedState: State<String>,
    onDelete: () -> Unit,
    onClear: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val enabled = typedState.value.isNotEmpty()
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = str(R.string.delete_last_digit),
                onLongClickLabel = str(R.string.delete_all),
                onClick = onDelete,
                onLongClick = onClear
            ),
        contentAlignment = Alignment.Center
    ) {
        if (enabled) {
            Icon(
                AppIcons.Backspace,
                contentDescription = str(R.string.delete),
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

/** 4×3 tuş takımı. Parametreleri kararlı olduğundan Compose, numara değişince bu bölümü atlar. */
@Composable
private fun DialKeypad(
    onDigit: (String) -> Unit,
    onZeroLongPress: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        for (row in DialKeyRows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (key in row) {
                    val onClick = remember(key, onDigit) { { onDigit(key.digit) } }
                    DialKey(
                        def = key,
                        onClick = onClick,
                        // 0'a uzun basma: '+'
                        onLongClick = if (key.digit == "0") onZeroLongPress else null,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Rakam tuşu (0–9, *, #): hiçbir basma efekti yok (indication = null; gri kutu / beyaz parlama
 * oluşmaz, arkaplan hiç değişmez). Dokunma hissi yalnızca hafif titreşimle verilir; basışta
 * tuş yeniden çizilmez.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialKey(
    def: DialKeyDef,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .height(80.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            def.digit,
            fontSize = 34.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.Light,
            color = colors.onSurface
        )
        if (def.voicemail) {
            Icon(
                AppIcons.Voicemail,
                contentDescription = str(R.string.voicemail),
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(width = 18.dp, height = 14.dp)
            )
        } else {
            Text(
                def.letters.ifEmpty { " " },
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DialMatchRow(match: DialMatch, settings: AppSettings, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name = match.contact.name, photoUri = match.contact.photoUri, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                match.contact.name,
                fontSize = settings.nameSp.sp,
                lineHeight = (settings.nameSp * 1.3f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurface
            )
            Text(
                match.phone.number,
                fontSize = settings.phoneSp.sp,
                lineHeight = (settings.phoneSp * 1.3f).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurfaceVariant
            )
        }
        Icon(
            Icons.Rounded.Call,
            contentDescription = str(R.string.call_x, match.contact.name),
            tint = callGreen(settings.darkTheme),
            modifier = Modifier.size(24.dp)
        )
    }
}
