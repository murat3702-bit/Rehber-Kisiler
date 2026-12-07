package com.example.buyukrehber.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.buyukrehber.data.AppSettings
import com.example.buyukrehber.data.Contact
import com.example.buyukrehber.data.PhoneNumber
import kotlinx.coroutines.Dispatchers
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
    DialKeyDef("*", ","), DialKeyDef("0", "+"), DialKeyDef("#", ";")
)

private val DialKeyRows: List<List<DialKeyDef>> = DialKeys.chunked(3)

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DialpadSheet(
    contacts: List<Contact>,
    settings: AppSettings,
    lastDialed: String?,
    onCall: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val typedState = rememberSaveable { mutableStateOf("") }
    var typed by typedState
    val phoneSp = settings.phoneSp

    // Tuş basımı anında ekrana yansır (typed doğrudan state); rehber eşleşmesi Default dispatcher'da
    // hesaplanır, yeni tuş gelince önceki hesap iptal edilir. Sonuç gelene dek önceki liste kalır.
    var matches by remember { mutableStateOf<List<DialMatch>>(emptyList()) }
    var matchedFor by remember { mutableStateOf("") }
    LaunchedEffect(contacts, typed) {
        if (typed.isEmpty()) {
            matches = emptyList()
            matchedFor = ""
        } else {
            val found = withContext(Dispatchers.Default) { dialpadMatches(contacts, typed) }
            matches = found
            matchedFor = typed
        }
    }

    // Kararlı (remember'lı) tuş geri çağrıları: tuş takımı her basışta yeniden çizilmez.
    val press = remember(haptic) {
        { ch: String ->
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

    fun callAndClose(number: String) {
        if (number.isBlank()) return
        onCall(number)
        typed = ""
        onDismiss()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 8.dp)
        ) {
            // Yazılan numara (büyük, ince, ortalı)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = typed.ifEmpty { "Numara girin" },
                    fontSize = (if (typed.isEmpty()) phoneSp else maxOf(phoneSp, 40)).sp,
                    lineHeight = ((if (typed.isEmpty()) phoneSp else maxOf(phoneSp, 40)) * 1.3f).sp,
                    fontWeight = if (typed.isEmpty()) FontWeight.Normal else FontWeight.Light,
                    color = if (typed.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Eşleşen rehber kişileri (yazdıkça anlık güncellenir)
            if (typed.isNotEmpty()) {
                if (matches.isEmpty() && matchedFor == typed) {
                    Text(
                        "Rehberde eşleşen kişi yok",
                        fontSize = 14.sp,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 140.dp)
                    ) {
                        items(matches, key = { it.key }) { m ->
                            DialMatchRow(
                                match = m,
                                settings = settings,
                                onClick = { callAndClose(m.phone.digits) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
            }

            // 4×3 tuş takımı (yalnızca kararlı parametreler: rakam basışlarında yeniden çizilmez)
            DialKeypad(onDigit = press, onZeroLongPress = pressPlus)

            // Alt satır: tuş takımını kapat · yeşil arama düğmesi · geri silme
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            AppIcons.Dialpad,
                            contentDescription = "Tuş takımını kapat",
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(DialpadCallGreen)
                        .clickable(role = Role.Button, onClickLabel = "Ara") {
                            if (typed.isEmpty()) {
                                // Boşken son aranan numarayı getirir (stok çeviriciler gibi).
                                typed = lastDialed.orEmpty()
                            } else {
                                callAndClose(typed)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Call,
                        contentDescription = "Ara",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                // Geri silme: arama ikonunun sağında
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                enabled = typed.isNotEmpty(),
                                role = Role.Button,
                                onClickLabel = "Son rakamı sil",
                                onLongClickLabel = "Tümünü sil",
                                onClick = { typed = typed.dropLast(1) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    typed = ""
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            AppIcons.Backspace,
                            contentDescription = "Sil",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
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
                    DialKey(
                        def = key,
                        onClick = { onDigit(key.digit) },
                        // 0'a uzun basma: '+'
                        onLongClick = if (key.digit == "0") onZeroLongPress else null,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DialKey(
    def: DialKeyDef,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            def.digit,
            fontSize = 32.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Light,
            color = colors.onSurface
        )
        if (def.voicemail) {
            Icon(
                AppIcons.Voicemail,
                contentDescription = "Sesli mesaj",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(width = 18.dp, height = 14.dp)
            )
        } else {
            Text(
                def.letters,
                fontSize = 12.sp,
                lineHeight = 13.sp,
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
            contentDescription = "${match.contact.name} kişisini ara",
            tint = callGreen(settings.darkTheme),
            modifier = Modifier.size(24.dp)
        )
    }
}
