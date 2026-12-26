package com.castlebattle.time.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.castlebattle.time.game.Biomes
import com.castlebattle.time.game.Factions
import com.castlebattle.time.game.FxBurst
import com.castlebattle.time.game.GameSnapshot
import com.castlebattle.time.game.LevelDef
import com.castlebattle.time.net.LanPhase
import com.castlebattle.time.net.LanRole
import com.castlebattle.time.net.LanUiState
import com.castlebattle.time.net.NetworkUtils
import com.castlebattle.time.ui.theme.RoyalColors

@Composable
fun RtlRoot(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        content()
    }
}

@Composable
fun RoyalPanel(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = RoyalColors.WoodDark.copy(alpha = 0.94f),
        border = BorderStroke(2.dp, RoyalColors.GoldMid),
        shadowElevation = 12.dp
    ) {
        content()
    }
}

@Composable
fun RoyalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = RoyalColors.GoldMid,
    contentColor: Color = RoyalColors.BgDeep,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = background,
            contentColor = contentColor,
            disabledContainerColor = RoyalColors.WoodLight.copy(alpha = 0.5f),
            disabledContentColor = RoyalColors.Muted
        ),
        border = BorderStroke(1.5.dp, RoyalColors.GoldBright.copy(alpha = if (enabled) 0.7f else 0.2f))
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun LobbyScreen(
    lobbyBg: Bitmap?,
    muted: Boolean,
    onToggleMute: () -> Unit,
    onSinglePlayer: () -> Unit,
    onMultiplayer: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize().background(RoyalColors.BgDeep)) {
        if (lobbyBg != null) {
            Image(
                bitmap = lobbyBg.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x88120B07), Color(0x55120B07), Color(0xCC120B07))
                        )
                    )
            )
        }

        // Mute button
        IconButton(
            onClick = onToggleMute,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp)
                .background(RoyalColors.WoodDark.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                .border(1.5.dp, RoyalColors.GoldMid, RoundedCornerShape(12.dp))
        ) {
            Icon(
                imageVector = if (muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                contentDescription = "الصوت",
                tint = RoyalColors.GoldBright
            )
        }

        // Center Royal Crest Card
        RoyalPanel(
            modifier = Modifier
                .align(Alignment.Center)
                .width(460.dp)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "⚔ عرش الملوك ⚔",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RoyalColors.GoldBright
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "معركة القلاع — نسخة الأندرويد المحلية",
                    fontSize = 14.sp,
                    color = RoyalColors.Muted
                )
                Spacer(Modifier.height(22.dp))
                RoyalButton(
                    text = "🎮 اللعب ضد البوت (60 مرحلة)",
                    onClick = onSinglePlayer,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                RoyalButton(
                    text = "📡 اللعب المحلي بدون إنترنت (Wi-Fi / نقطة اتصال)",
                    onClick = onMultiplayer,
                    background = RoyalColors.WoodLight,
                    contentColor = RoyalColors.Ivory,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Text(
            text = "لا يتطلب إنترنت · اتصال محلي مباشر بين جوالين عبر TCP",
            fontSize = 12.sp,
            color = RoyalColors.Muted,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
        )
    }
}

@Composable
fun LevelSelectScreen(
    levels: List<LevelDef>,
    onBack: () -> Unit,
    onSelectLevel: (LevelDef) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(RoyalColors.BgVelvet, RoyalColors.BgDeep)))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .background(RoyalColors.WoodDark, RoundedCornerShape(10.dp))
                    .border(1.dp, RoyalColors.GoldMid, RoundedCornerShape(10.dp))
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = RoyalColors.GoldBright)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = "اختر المعركة (${levels.size} مرحلة)",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = RoyalColors.GoldBright
            )
        }
        Spacer(Modifier.height(14.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 185.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(levels) { lv ->
                val biome = Biomes.styleFor(lv.theme)
                val diffColor = when (lv.diff) {
                    "easy" -> RoyalColors.Ok
                    "hard" -> RoyalColors.Danger
                    else -> RoyalColors.GoldBright
                }
                val diffLabel = when (lv.diff) {
                    "easy" -> "سهل"
                    "hard" -> "صعب"
                    else -> "متوسط"
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RoyalColors.WoodDark,
                    border = BorderStroke(1.5.dp, RoyalColors.GoldDeep),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectLevel(lv) }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "المرحلة ${lv.id}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = RoyalColors.GoldBright
                            )
                            Text(
                                text = diffLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = diffColor
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Brush.horizontalGradient(listOf(biome.bgTop, biome.roadFill, biome.bgBottom)))
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = lv.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RoyalColors.Ivory,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MultiplayerChoiceScreen(
    onBack: () -> Unit,
    onCreateRoom: (playerName: String) -> Unit,
    onJoinRoom: (playerName: String) -> Unit
) {
    var name by remember { mutableStateOf("قائد القلعة") }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(RoyalColors.BgVelvet, RoyalColors.BgDeep)))
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp)
                .background(RoyalColors.WoodDark, RoundedCornerShape(10.dp))
                .border(1.dp, RoyalColors.GoldMid, RoundedCornerShape(10.dp))
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = RoyalColors.GoldBright)
        }

        RoyalPanel(
            modifier = Modifier
                .align(Alignment.Center)
                .width(520.dp)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.Wifi, contentDescription = null, tint = RoyalColors.GoldBright, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(6.dp))
                Text("اللعب المحلي بدون إنترنت", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = RoyalColors.GoldBright)
                Text(
                    "اتصلا بنفس شبكة Wi-Fi أو شغّل نقطة الاتصال من أحد الجوالين",
                    fontSize = 13.sp,
                    color = RoyalColors.Muted,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(18) },
                    label = { Text("اسمك في المعركة") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = RoyalColors.GoldBright,
                        unfocusedBorderColor = RoyalColors.GoldDeep,
                        focusedTextColor = RoyalColors.Ivory,
                        unfocusedTextColor = RoyalColors.Ivory
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RoyalButton(
                        text = "👑 إنشاء غرفة",
                        onClick = { onCreateRoom(name) },
                        modifier = Modifier.weight(1f)
                    )
                    RoyalButton(
                        text = "⚔ الانضمام لغرفة",
                        onClick = { onJoinRoom(name) },
                        background = RoyalColors.WoodLight,
                        contentColor = RoyalColors.Ivory,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun HostWaitingScreen(
    lanState: LanUiState,
    duelLevels: List<LevelDef>,
    onRefreshIp: () -> Unit,
    onSelectLevel: (Int) -> Unit,
    onStartCountdown: () -> Unit,
    onExit: () -> Unit
) {
    val qrPayload = remember(lanState.localIp, lanState.joinCode) {
        if (lanState.localIp.isNotEmpty()) "CBT:${lanState.localIp}:${NetworkUtils.TCP_PORT}:${lanState.joinCode}" else ""
    }
    val qrBitmap = remember(qrPayload) {
        if (qrPayload.isNotEmpty()) NetworkUtils.generateQrBitmap(qrPayload, 380) else null
    }
    val guestJoined = lanState.guestName != "في انتظار الضيف..." && lanState.guestName.isNotBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(RoyalColors.BgVelvet, RoyalColors.BgDeep)))
            .padding(14.dp)
    ) {
        RoyalPanel(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // QR Code + Detected IP column
                Column(
                    modifier = Modifier
                        .width(240.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("رمز الانضمام السريع", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = RoyalColors.GoldBright)
                    Spacer(Modifier.height(8.dp))
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR Code",
                            modifier = Modifier
                                .size(170.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(2.dp, RoyalColors.GoldMid, RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(170.dp)
                                .background(RoyalColors.BgDeep, RoundedCornerShape(12.dp))
                                .border(2.dp, RoyalColors.Danger, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("لا يوجد IP", color = RoyalColors.Danger, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = RoyalColors.BgDeep,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, RoyalColors.GoldMid),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("رقم الغرفة القصير", fontSize = 11.sp, color = RoyalColors.Muted)
                            Text(
                                text = lanState.joinCode.ifEmpty { "------" },
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = RoyalColors.GoldBright
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "IP: ${lanState.localIp.ifEmpty { "غير مكتشف" }}:${NetworkUtils.TCP_PORT}",
                                fontSize = 12.sp,
                                color = RoyalColors.Ivory
                            )
                            if (lanState.ipCandidates.size > 1) {
                                Text(
                                    text = "بدائل: ${lanState.ipCandidates.drop(1).joinToString(" , ")}",
                                    fontSize = 10.sp,
                                    color = RoyalColors.Muted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = onRefreshIp) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = RoyalColors.GoldBright, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تحديث عنوان IP", color = RoyalColors.GoldBright, fontSize = 12.sp)
                    }
                }

                // Right column: Status, Map Picker, Start & Exit
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("👑 غرفة المضيف", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = RoyalColors.GoldBright)
                        OutlinedButton(onClick = onExit) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = RoyalColors.Danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("خروج", color = RoyalColors.Danger)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(lanState.statusMessage, fontSize = 13.sp, color = RoyalColors.Muted)
                    Spacer(Modifier.height(12.dp))

                    // Player cards
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = RoyalColors.BgDeep,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.5.dp, Factions.get(0).main),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("المضيف (الأزرق)", fontSize = 11.sp, color = Factions.get(0).light)
                                Text(lanState.hostName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = RoyalColors.Ivory)
                                Text("● جاهز", fontSize = 12.sp, color = RoyalColors.Ok)
                            }
                        }
                        Surface(
                            color = RoyalColors.BgDeep,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.5.dp, Factions.get(1).main),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("الضيف (الأحمر)", fontSize = 11.sp, color = Factions.get(1).light)
                                Text(lanState.guestName, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = RoyalColors.Ivory)
                                Text(
                                    text = if (guestJoined) (if (lanState.guestReady) "● جاهز" else "● متصل") else "○ في الانتظار...",
                                    fontSize = 12.sp,
                                    color = if (guestJoined) RoyalColors.Ok else RoyalColors.Muted
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    Text("اختر خريطة المواجهة:", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = RoyalColors.GoldBright)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(duelLevels) { lv ->
                            val selected = lv.id == lanState.selectedLevelId
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) RoyalColors.GoldMid else RoyalColors.BgDeep,
                                border = BorderStroke(1.dp, if (selected) RoyalColors.GoldBright else RoyalColors.GoldDeep),
                                modifier = Modifier.clickable { onSelectLevel(lv.id) }
                            ) {
                                Text(
                                    text = "#${lv.id} ${lv.name}",
                                    color = if (selected) RoyalColors.BgDeep else RoyalColors.Ivory,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))
                    RoyalButton(
                        text = if (guestJoined) "⚔ بدء العد التنازلي (3-2-1)" else "بانتظار انضمام الضيف...",
                        onClick = onStartCountdown,
                        enabled = guestJoined && lanState.phase != LanPhase.COUNTDOWN,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
fun GuestJoinScreen(
    lanState: LanUiState,
    onAutoDiscover: () -> Unit,
    onManualJoin: (String) -> Unit,
    onToggleReady: (Boolean) -> Unit,
    onExit: () -> Unit
) {
    var manualInput by remember { mutableStateOf("") }
    val connected = lanState.phase == LanPhase.GUEST_WAITING && lanState.connectedHostIp.isNotEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(RoyalColors.BgVelvet, RoyalColors.BgDeep)))
            .padding(16.dp)
    ) {
        RoyalPanel(
            modifier = Modifier
                .align(Alignment.Center)
                .width(540.dp)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("⚔ الانضمام لغرفة محلية", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = RoyalColors.GoldBright)
                    OutlinedButton(onClick = onExit) {
                        Text("خروج", color = RoyalColors.Danger)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(lanState.statusMessage, fontSize = 13.sp, color = RoyalColors.Ivory, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))

                if (lanState.phase == LanPhase.GUEST_SEARCHING) {
                    CircularProgressIndicator(color = RoyalColors.GoldBright)
                    Spacer(Modifier.height(12.dp))
                } else if (connected) {
                    Surface(
                        color = RoyalColors.BgDeep,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, RoyalColors.Ok),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("متصل بالمضيف: ${lanState.hostName}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = RoyalColors.GoldBright)
                            Text("العنوان: ${lanState.connectedHostIp}:${NetworkUtils.TCP_PORT} · الخريطة #${lanState.selectedLevelId}", fontSize = 12.sp, color = RoyalColors.Muted)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    RoyalButton(
                        text = if (lanState.guestReady) "✓ جاهز للمعركة (إلغاء)" else "أنا جاهز للمعركة!",
                        onClick = { onToggleReady(!lanState.guestReady) },
                        background = if (lanState.guestReady) RoyalColors.OkDark else RoyalColors.GoldMid,
                        contentColor = if (lanState.guestReady) RoyalColors.Ivory else RoyalColors.BgDeep,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    RoyalButton(
                        text = "🔍 بحث تلقائي على الشبكة / نقطة الاتصال",
                        onClick = onAutoDiscover,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("— أو الإدخال اليدوي (خطة بديلة) —", fontSize = 12.sp, color = RoyalColors.Muted)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = manualInput,
                            onValueChange = { manualInput = it },
                            label = { Text("IP أو رمز الغرفة (XXXX-XXX)") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = RoyalColors.GoldBright,
                                unfocusedBorderColor = RoyalColors.GoldDeep,
                                focusedTextColor = RoyalColors.Ivory,
                                unfocusedTextColor = RoyalColors.Ivory
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        RoyalButton(
                            text = "اتصال",
                            onClick = { onManualJoin(manualInput) },
                            background = RoyalColors.WoodLight,
                            contentColor = RoyalColors.Ivory,
                            modifier = Modifier.width(105.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CountdownOverlay(seconds: Int) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xBB120B07)),
        contentAlignment = Alignment.Center
    ) {
        RoyalPanel {
            Column(
                modifier = Modifier.padding(horizontal = 48.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("تبدأ المعركة المتزامنة خلال", fontSize = 18.sp, color = RoyalColors.Muted)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (seconds > 0) seconds.toString() else "انطلاق!",
                    fontSize = 68.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RoyalColors.GoldBright
                )
            }
        }
    }
}

@Composable
fun BattleScreen(
    snapshot: GameSnapshot,
    fxBursts: List<FxBurst>,
    bgBitmap: Bitmap?,
    myPlayerId: Int,
    sendPct: Float,
    isMultiplayer: Boolean,
    lanState: LanUiState,
    neighborLookup: (Int) -> Set<Int>,
    onChangeSendPct: (Float) -> Unit,
    onSendTroops: (Int, Int) -> Unit,
    onUpgradeNode: (Int) -> Unit,
    onPauseToggle: () -> Unit,
    onExitToLobby: () -> Unit
) {
    var selectedNodeId by remember { mutableStateOf<Int?>(null) }
    val selectedNode = snapshot.nodes.firstOrNull { it.id == selectedNodeId }
    val myGold = snapshot.goldByPlayer[myPlayerId] ?: 0
    val faction = Factions.get(myPlayerId)

    Box(modifier = Modifier.fillMaxSize()) {
        // Live battlefield Canvas
        BattlefieldCanvas(
            snapshot = snapshot,
            fxBursts = fxBursts,
            bgBitmap = bgBitmap,
            myPlayerId = myPlayerId,
            neighborLookup = neighborLookup,
            selectedNodeId = selectedNodeId,
            onSelectNode = { selectedNodeId = it },
            onSendTroops = onSendTroops,
            onTapUpgrade = onUpgradeNode,
            modifier = Modifier.fillMaxSize()
        )

        // Compact Royal Top HUD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Player faction + Gold pill
            Surface(
                color = RoyalColors.WoodDark.copy(alpha = 0.90f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, faction.main)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (isMultiplayer) (if (lanState.role == LanRole.HOST) "أنت: المضيف" else "أنت: الضيف") else "جيشك: ${faction.nameAr}",
                        color = faction.light,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text("💰 $myGold", color = RoyalColors.GoldBright, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    if (isMultiplayer) {
                        Icon(Icons.Default.Groups, contentDescription = null, tint = RoyalColors.Ok, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Send percentage selector (25% / 50% / 75% / 100%)
            Surface(
                color = RoyalColors.WoodDark.copy(alpha = 0.90f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, RoyalColors.GoldMid)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(0.25f to "25%", 0.5f to "50%", 0.75f to "75%", 1.0f to "100%").forEach { (pct, label) ->
                        val active = kotlin.math.abs(sendPct - pct) < 0.05f
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) RoyalColors.GoldMid else Color.Transparent)
                                .clickable { onChangeSendPct(pct) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (active) RoyalColors.BgDeep else RoyalColors.Ivory,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Pause & Exit
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = onPauseToggle,
                    modifier = Modifier
                        .size(38.dp)
                        .background(RoyalColors.WoodDark.copy(alpha = 0.9f), RoundedCornerShape(10.dp))
                        .border(1.5.dp, RoyalColors.GoldMid, RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = if (snapshot.status == "paused") Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = "إيقاف مؤقت",
                        tint = RoyalColors.GoldBright
                    )
                }
                IconButton(
                    onClick = onExitToLobby,
                    modifier = Modifier
                        .size(38.dp)
                        .background(RoyalColors.DangerDark.copy(alpha = 0.9f), RoundedCornerShape(10.dp))
                        .border(1.5.dp, RoyalColors.Danger, RoundedCornerShape(10.dp))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "خروج", tint = RoyalColors.Ivory)
                }
            }
        }

        // Bottom contextual Upgrade bar when own castle selected
        if (selectedNode != null && selectedNode.owner == myPlayerId && selectedNode.lvl < 3) {
            val canAfford = myGold >= selectedNode.upgradeCost
            Surface(
                color = RoyalColors.WoodDark.copy(alpha = 0.94f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, RoyalColors.GoldBright),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${selectedNode.type.labelAr} (${selectedNode.type.badgeAr}) · مستوى ${selectedNode.lvl}",
                        color = RoyalColors.Ivory,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    RoyalButton(
                        text = "ترقية (${selectedNode.upgradeCost}💰)",
                        onClick = { onUpgradeNode(selectedNode.id) },
                        enabled = canAfford,
                        modifier = Modifier.height(36.dp)
                    )
                }
            }
        }

        // Reconnecting / Disconnected overlay during multiplayer
        if (isMultiplayer && (lanState.phase == LanPhase.RECONNECTING || lanState.phase == LanPhase.DISCONNECTED)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC120B07)),
                contentAlignment = Alignment.Center
            ) {
                RoyalPanel(modifier = Modifier.width(420.dp)) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (lanState.phase == LanPhase.RECONNECTING) {
                            CircularProgressIndicator(color = RoyalColors.GoldBright)
                            Spacer(Modifier.height(12.dp))
                        }
                        Text(
                            text = if (lanState.phase == LanPhase.RECONNECTING) "انقطع الاتصال مؤقتًا" else "انتهت الغرفة",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = RoyalColors.GoldBright
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(lanState.statusMessage, color = RoyalColors.Ivory, fontSize = 14.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(16.dp))
                        RoyalButton(
                            text = "خروج للوبي",
                            onClick = onExitToLobby,
                            background = RoyalColors.Danger,
                            contentColor = RoyalColors.Ivory,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Pause Overlay
        if (snapshot.status == "paused" && lanState.phase != LanPhase.RECONNECTING && lanState.phase != LanPhase.DISCONNECTED) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xAA120B07)),
                contentAlignment = Alignment.Center
            ) {
                RoyalPanel(modifier = Modifier.width(340.dp)) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("المعركة متوقفة مؤقتًا", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = RoyalColors.GoldBright)
                        RoyalButton(text = "متابعة اللعب", onClick = onPauseToggle, modifier = Modifier.fillMaxWidth())
                        RoyalButton(
                            text = "خروج للوبي",
                            onClick = onExitToLobby,
                            background = RoyalColors.Danger,
                            contentColor = RoyalColors.Ivory,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Victory / Defeat Overlay
        if (snapshot.status.startsWith("win_")) {
            val iWon = (snapshot.winner == myPlayerId)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xBB120B07)),
                contentAlignment = Alignment.Center
            ) {
                RoyalPanel(modifier = Modifier.width(380.dp)) {
                    Column(
                        modifier = Modifier.padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (iWon) "👑 انتصار ملكي ساحق! 👑" else "⚔ هزيمة — حاول مرة أخرى",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (iWon) RoyalColors.GoldBright else RoyalColors.Danger,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "الوقت: ${snapshot.elapsed.toInt()} ثانية",
                            color = RoyalColors.Muted,
                            fontSize = 14.sp
                        )
                        RoyalButton(text = "العودة للوبي", onClick = onExitToLobby, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
