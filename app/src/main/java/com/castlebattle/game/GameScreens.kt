package com.castlebattle.game

import android.graphics.Paint
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.ceil

@Composable
fun CastleBattleApp(
    controller: GameController,
    onRequestScanQr: () -> Unit
) {
    // Drive smooth 60fps simulation/interpolation loop
    LaunchedEffect(controller) {
        while (true) {
            withFrameNanos { frameNanos ->
                controller.onFrame(frameNanos / 1_000_000L)
            }
        }
    }

    val state by controller.uiState
    val showJoin by controller.showJoinDialog

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A))
    ) {
        // Always keep world battlefield drawn in true LEFT/RIGHT coordinates
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            BattlefieldCanvasLayer(controller = controller, state = state)
        }

        if (state.mode == AppMode.MENU) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MainMenuOverlay(
                    state = state,
                    onHostClick = { controller.startHostRoom() },
                    onJoinClick = { controller.openJoinDialog() },
                    onSinglePlayerClick = { controller.startSinglePlayer() },
                    onDifficultyChange = { controller.setDifficulty(it) },
                    onToggleMute = { controller.toggleMute() }
                )
            }
        } else {
            // In-game HUD: Top bar stays LTR so Blue HP sits above Left Castle and Red HP sits above Right Castle!
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                TopBattleHud(
                    state = state,
                    onToggleMute = { controller.toggleMute() },
                    onExit = { controller.leaveToMenu() },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }

            // Bottom unit cards (RTL text inside each card)
            if (state.snapshot.phase == GamePhase.PLAYING || state.snapshot.phase == GamePhase.COUNTDOWN) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    BottomUnitBar(
                        localTeam = state.localTeam,
                        gold = if (state.localTeam == Team.LEFT) state.snapshot.leftGold else state.snapshot.rightGold,
                        frenzy = state.snapshot.frenzy,
                        cooldownLeft = state.spawnCooldownLeft,
                        enabled = state.snapshot.phase == GamePhase.PLAYING,
                        onSpawn = { controller.spawnUnit(it) },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }

            // Waiting Lobby (Host)
            if (state.mode == AppMode.MULTI_HOST && state.snapshot.phase == GamePhase.WAITING) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HostLobbyOverlay(
                        state = state,
                        onSelectIp = { controller.selectHostIp(it) },
                        onRefreshNetwork = { controller.refreshHostNetwork() },
                        onExit = { controller.leaveToMenu() }
                    )
                }
            }

            // Guest initial waiting (before countdown arrives)
            if (state.mode == AppMode.MULTI_GUEST && state.snapshot.phase == GamePhase.WAITING) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    WaitingSimpleOverlay(
                        title = "تم الاتصال بالمضيف!",
                        subtitle = "بانتظار بدء العد التنازلي...",
                        onExit = { controller.leaveToMenu() }
                    )
                }
            }

            // Countdown Overlay (3, 2, 1, ابدأ!)
            if (state.snapshot.phase == GamePhase.COUNTDOWN) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    CountdownOverlay(
                        countdownSec = state.snapshot.countdownSec,
                        localTeam = state.localTeam,
                        isMultiplayer = state.mode != AppMode.SINGLE_PLAYER
                    )
                }
            }

            // Pause / Disconnect / Reconnecting Overlay
            if (state.snapshot.phase == GamePhase.PAUSED) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    DisconnectOverlay(
                        isHost = state.mode == AppMode.MULTI_HOST,
                        reconnecting = state.reconnecting,
                        attempt = state.reconnectAttempt,
                        elapsedSec = state.snapshot.pauseElapsedSec,
                        onRetryNow = { controller.retryReconnectNow() },
                        onExit = { controller.leaveToMenu() }
                    )
                }
            }

            // Game Over Overlay
            if (state.snapshot.phase == GamePhase.GAME_OVER) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    GameOverOverlay(
                        state = state,
                        onRematch = { controller.requestRematch() },
                        onExit = { controller.leaveToMenu() }
                    )
                }
            }
        }

        // Join Room Dialog
        if (showJoin) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                JoinRoomDialog(
                    input = controller.joinInputText.value,
                    errorText = controller.joinErrorText.value,
                    isJoining = controller.isJoining.value,
                    onInputChange = {
                        controller.joinInputText.value = it
                        controller.joinErrorText.value = ""
                    },
                    onScanQr = onRequestScanQr,
                    onAutoDiscover = { controller.autoDiscoverAndJoin() },
                    onJoin = { controller.joinByRawInput(controller.joinInputText.value) },
                    onDismiss = { controller.dismissJoinDialog() }
                )
            }
        }
    }
}

@Composable
private fun BattlefieldCanvasLayer(
    controller: GameController,
    state: MatchUiState
) {
    val timeSec by controller.visualTimeSec
    val leftShake by controller.leftCastleShake
    val rightShake by controller.rightCastleShake

    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawBattlefield(
            snapshot = state.snapshot,
            localTeam = state.localTeam,
            timeSec = timeSec,
            particles = controller.particles,
            floatingTexts = controller.floatingTexts,
            leftHitShake = leftShake,
            rightHitShake = rightShake,
            unitDisplayX = { controller.getDisplayX(it) },
            drawTextCallback = { text, x, y, color, sizePx, alpha ->
                val native = drawContext.canvas.nativeCanvas
                textPaint.textSize = sizePx
                textPaint.style = Paint.Style.STROKE
                textPaint.strokeWidth = 4f
                textPaint.color = Color.Black.copy(alpha = alpha * 0.8f).toArgb()
                native.drawText(text, x, y, textPaint)

                textPaint.style = Paint.Style.FILL
                textPaint.color = color.copy(alpha = alpha).toArgb()
                native.drawText(text, x, y, textPaint)
            }
        )
    }
}

@Composable
private fun MainMenuOverlay(
    state: MatchUiState,
    onHostClick: () -> Unit,
    onJoinClick: () -> Unit,
    onSinglePlayerClick: () -> Unit,
    onDifficultyChange: (BotDifficulty) -> Unit,
    onToggleMute: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF0F172A).copy(alpha = 0.62f),
                        Color(0xFF0F172A).copy(alpha = 0.45f),
                        Color(0xFF0F172A).copy(alpha = 0.78f)
                    )
                )
            )
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        // Mute toggle top corner
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0F172A).copy(alpha = 0.75f))
                .border(1.dp, Color(0xFFFBBF24).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .clickable(onClick = onToggleMute)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = if (state.muted) "🔇 صامت" else "🔊 الصوت",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Game Title
            Text(
                text = "⚔️ معركة القلاع 🏰",
                fontSize = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFFFDE68A),
                textAlign = TextAlign.Center
            )
            Text(
                text = "CASTLE BATTLE TIME",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                color = Color(0xFFE2E8F0)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Primary Multiplayer buttons side-by-side in landscape
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MenuActionButton(
                    title = "إنشاء غرفة",
                    subtitle = "مضيف (بدون إنترنت)",
                    bgColor = Color(0xFF2563EB),
                    borderColor = Color(0xFF93C5FD),
                    onClick = onHostClick,
                    modifier = Modifier.weight(1f)
                )
                MenuActionButton(
                    title = "الانضمام لغرفة",
                    subtitle = "QR أو رمز أو IP",
                    bgColor = Color(0xFFDC2626),
                    borderColor = Color(0xFFFCA5A5),
                    onClick = onJoinClick,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Single Player card with difficulty chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0F172A).copy(alpha = 0.85f))
                    .border(1.5.dp, Color(0xFFF59E0B).copy(alpha = 0.7f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "لاعب واحد (ضد البوت)",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BotDifficulty.entries.forEach { diff ->
                            val selected = state.difficulty == diff
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) Color(0xFFF59E0B) else Color(0xFF1E293B))
                                    .clickable { onDifficultyChange(diff) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = diff.labelAr,
                                    color = if (selected) Color(0xFF0F172A) else Color(0xFFCBD5E1),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Button(
                    onClick = onSinglePlayerClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFF59E0B),
                        contentColor = Color(0xFF0F172A)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "ابدأ اللعب",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "للعب الجماعي: اربط الجوالين بنفس شبكة Wi-Fi أو نقطة اتصال أحدهما بدون إنترنت",
                color = Color(0xFFE2E8F0).copy(alpha = 0.9f),
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun MenuActionButton(
    title: String,
    subtitle: String,
    bgColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor.copy(alpha = 0.93f))
            .border(2.dp, borderColor.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = subtitle,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TopBattleHud(
    state: MatchUiState,
    onToggleMute: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snap = state.snapshot
    val mins = (snap.remainingSec.toInt() / 60).coerceAtLeast(0)
    val secs = (snap.remainingSec.toInt() % 60).coerceAtLeast(0)
    val timeText = "%d:%02d".format(mins, secs)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left Castle HP (Blue)
        CastleHealthBar(
            label = if (state.localTeam == Team.LEFT) "قلعتك (الأزرق)" else "الخصم (الأزرق)",
            hp = snap.leftHp,
            maxHp = GameConstants.CASTLE_MAX_HP,
            fillColor = TeamColors.blueMain,
            highlight = state.localTeam == Team.LEFT,
            alignEnd = false,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.width(8.dp))

        // Center timer + controls
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0F172A).copy(alpha = 0.86f))
                .border(
                    width = 1.5.dp,
                    color = if (snap.frenzy) Color(0xFFF59E0B) else Color(0xFF475569),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (state.muted) "🔇" else "🔊",
                    fontSize = 15.sp,
                    modifier = Modifier.clickable(onClick = onToggleMute)
                )
                Text(
                    text = timeText,
                    color = if (snap.frenzy) Color(0xFFFDE047) else Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = "✕",
                    color = Color(0xFFFCA5A5),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.clickable(onClick = onExit)
                )
            }
            if (snap.frenzy && snap.phase == GamePhase.PLAYING) {
                Text(
                    text = "⚡ ذهب سريع ×2",
                    color = Color(0xFFFBBF24),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Right Castle HP (Red)
        CastleHealthBar(
            label = if (state.localTeam == Team.RIGHT) "قلعتك (الأحمر)" else "الخصم (الأحمر)",
            hp = snap.rightHp,
            maxHp = GameConstants.CASTLE_MAX_HP,
            fillColor = TeamColors.redMain,
            highlight = state.localTeam == Team.RIGHT,
            alignEnd = true,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CastleHealthBar(
    label: String,
    hp: Int,
    maxHp: Int,
    fillColor: Color,
    highlight: Boolean,
    alignEnd: Boolean,
    modifier: Modifier = Modifier
) {
    val ratio = (hp.toFloat() / maxHp).coerceIn(0f, 1f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0F172A).copy(alpha = 0.78f))
            .border(
                width = if (highlight) 2.dp else 1.dp,
                color = if (highlight) Color(0xFFFBBF24) else Color(0xFF475569),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (alignEnd) {
                Text(
                    text = "$hp/$maxHp",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = label,
                    color = if (highlight) Color(0xFFFDE68A) else Color(0xFFE2E8F0),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            } else {
                Text(
                    text = label,
                    color = if (highlight) Color(0xFFFDE68A) else Color(0xFFE2E8F0),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$hp/$maxHp",
                    color = Color.White,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF1E293B))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(ratio)
                    .align(if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart)
                    .clip(RoundedCornerShape(5.dp))
                    .background(fillColor)
            )
        }
    }
}

@Composable
private fun BottomUnitBar(
    localTeam: Team,
    gold: Float,
    frenzy: Boolean,
    cooldownLeft: Float,
    enabled: Boolean,
    onSpawn: (UnitType) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Gold pill
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0F172A).copy(alpha = 0.9f))
                .border(
                    width = 2.dp,
                    color = if (frenzy) Color(0xFFFDE047) else Color(0xFFF59E0B),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "🪙 ${gold.toInt()}",
                color = Color(0xFFFDE047),
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = if (frenzy) "+30/ث" else "+18/ث",
                color = if (frenzy) Color(0xFFFDBA74) else Color(0xFFCBD5E1),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // 4 Unit Cards
        UnitType.entries.forEach { type ->
            val canAfford = gold >= type.cost
            val clickable = enabled && canAfford && cooldownLeft <= 0f
            val borderColor = when {
                !canAfford -> Color(0xFF475569)
                localTeam == Team.LEFT -> Color(0xFF60A5FA)
                else -> Color(0xFFF87171)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(68.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (canAfford) Color(0xFF0F172A).copy(alpha = 0.9f)
                        else Color(0xFF0F172A).copy(alpha = 0.62f)
                    )
                    .border(
                        width = if (canAfford) 2.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .alpha(if (canAfford) 1f else 0.65f)
                    .clickable(enabled = clickable) { onSpawn(type) }
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1E293B))
                    ) {
                        drawUnitCardIcon(type, localTeam)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = type.nameAr,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = type.shortRoleAr,
                            color = Color(0xFFCBD5E1),
                            fontSize = 9.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "🪙 ${type.cost}",
                            color = if (canAfford) Color(0xFFFDE047) else Color(0xFFF87171),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HostLobbyOverlay(
    state: MatchUiState,
    onSelectIp: (String) -> Unit,
    onRefreshNetwork: () -> Unit,
    onExit: () -> Unit
) {
    val qrBitmap = remember(state.qrPayload) {
        if (state.qrPayload.isNotEmpty()) QrUtils.generateQrBitmap(state.qrPayload, 360) else null
    }
    val pulse = rememberInfiniteTransition(label = "waitPulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulseAlpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A).copy(alpha = 0.84f))
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1E293B))
                .border(2.dp, Color(0xFF3B82F6), RoundedCornerShape(20.dp))
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // QR code box
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White)
                    .padding(10.dp)
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "QR Code",
                        modifier = Modifier.size(168.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(168.dp)
                            .background(Color(0xFFE2E8F0)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "لا توجد شبكة\nمكتشفة",
                            color = Color(0xFF475569),
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "امسح الرمز من الجوال الثاني",
                    color = Color(0xFF0F172A),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Room details & IP switcher
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .alpha(pulseAlpha)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                    )
                    Text(
                        text = "بانتظار انضمام اللاعب الثاني...",
                        color = Color(0xFFFDE68A),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                if (state.hostIps.isEmpty()) {
                    Text(
                        text = "لم يتم اكتشاف شبكة Wi-Fi أو نقطة اتصال. فعّل نقطة الاتصال أو اتصل بنفس الشبكة ثم اضغط \"تحديث الشبكة\".",
                        color = Color(0xFFFCA5A5),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        InfoBadge(
                            label = "عنوان IP",
                            value = "${state.selectedHostIp}:${state.port}",
                            modifier = Modifier.weight(1f)
                        )
                        InfoBadge(
                            label = "رمز الانضمام",
                            value = state.joinCode,
                            valueColor = Color(0xFFFDE047),
                            modifier = Modifier.weight(0.85f)
                        )
                    }

                    if (state.hostIps.size > 1) {
                        Text(
                            text = "تم اكتشاف أكثر من عنوان، اختر المناسب:",
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.sp
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.hostIps.forEach { ip ->
                                val selected = ip == state.selectedHostIp
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) Color(0xFF2563EB) else Color(0xFF0F172A))
                                        .border(1.dp, if (selected) Color(0xFF93C5FD) else Color(0xFF475569), RoundedCornerShape(8.dp))
                                        .clickable { onSelectIp(ip) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = ip,
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.errorBanner.isNotBlank()) {
                    Text(
                        text = state.errorBanner,
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = "أنت الفريق الأزرق (القلعة اليسرى). المضيف هو مصدر الحقيقة وتبدأ المعركة تلقائيًا عند انضمام خصمك.",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.5.sp
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onRefreshNetwork,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0EA5E9)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("تحديث الشبكة", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onExit,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("إلغاء وخروج", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoBadge(
    label: String,
    value: String,
    valueColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0F172A))
            .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, color = Color(0xFF94A3B8), fontSize = 11.sp)
        Text(
            text = value,
            color = valueColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun JoinRoomDialog(
    input: String,
    errorText: String,
    isJoining: Boolean,
    onInputChange: (String) -> Unit,
    onScanQr: () -> Unit,
    onAutoDiscover: () -> Unit,
    onJoin: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1E293B))
                .border(2.dp, Color(0xFFEF4444), RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "الانضمام إلى غرفة",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )

            Button(
                onClick = onAutoDiscover,
                enabled = !isJoining,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "📡 بحث تلقائي عن الغرفة (Wi-Fi / نقطة اتصال)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }

            Button(
                onClick = onScanQr,
                enabled = !isJoining,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "📷 مسح رمز QR",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }

            Text(
                text = "أو أدخل عنوان IP أو الرمز القصير يدويًا:",
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp
            )

            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    enabled = !isJoining,
                    singleLine = true,
                    placeholder = { Text("192.168.43.1  or  1HGH-75K", color = Color(0xFF64748B), fontSize = 13.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFBBF24),
                        unfocusedBorderColor = Color(0xFF475569),
                        focusedContainerColor = Color(0xFF0F172A),
                        unfocusedContainerColor = Color(0xFF0F172A)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (errorText.isNotBlank()) {
                Text(
                    text = errorText,
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onJoin,
                    enabled = !isJoining && input.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (isJoining) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Text("انضمام", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(0.75f)
                ) {
                    Text("رجوع", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CountdownOverlay(
    countdownSec: Float,
    localTeam: Team,
    isMultiplayer: Boolean
) {
    val value = ceil(countdownSec.toDouble()).toInt()
    val label = if (value in 1..3) "$value" else "ابدأ!"
    val scale = 1f + (countdownSec % 1f) * 0.25f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A).copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                color = if (value in 1..3) Color(0xFFFDE047) else Color(0xFF4ADE80),
                fontSize = 84.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.scale(scale)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isMultiplayer) {
                    "أنت الفريق ${localTeam.labelAr} (${if (localTeam == Team.LEFT) "اليسار" else "اليمين"})"
                } else {
                    "دمّر قلعة الخصم الحمراء!"
                },
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun WaitingSimpleOverlay(
    title: String,
    subtitle: String,
    onExit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A).copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1E293B))
                .border(2.dp, Color(0xFF38BDF8), RoundedCornerShape(18.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(color = Color(0xFFFBBF24))
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = Color(0xFFCBD5E1), fontSize = 14.sp)
            OutlinedButton(onClick = onExit) {
                Text("خروج", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DisconnectOverlay(
    isHost: Boolean,
    reconnecting: Boolean,
    attempt: Int,
    elapsedSec: Int,
    onRetryNow: () -> Unit,
    onExit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A).copy(alpha = 0.82f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF1E293B))
                .border(2.dp, Color(0xFFF59E0B), RoundedCornerShape(20.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CircularProgressIndicator(color = Color(0xFFF59E0B))
            Text(
                text = "انقطع الاتصال — أُوقفت اللعبة مؤقتًا",
                color = Color(0xFFFDE68A),
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = if (isHost) {
                    "بانتظار إعادة اتصال اللاعب الثاني... (${elapsedSec} ث)"
                } else if (reconnecting) {
                    "جارٍ محاولة إعادة الاتصال بالمضيف... (المحاولة $attempt)"
                } else {
                    "جارٍ التحقق من الاتصال بالمضيف..."
                },
                color = Color(0xFFE2E8F0),
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!isHost) {
                    Button(
                        onClick = onRetryNow,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("إعادة المحاولة الآن", fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onExit,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("خروج", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun GameOverOverlay(
    state: MatchUiState,
    onRematch: () -> Unit,
    onExit: () -> Unit
) {
    val snap = state.snapshot
    val iWon = snap.winner == state.localTeam
    val headline = when {
        snap.isDraw -> "🤝 تعادل!"
        iWon -> "🏆 انتصرت!"
        else -> "💔 خسرت!"
    }
    val headlineColor = when {
        snap.isDraw -> Color(0xFFFDE047)
        iWon -> Color(0xFF4ADE80)
        else -> Color(0xFFF87171)
    }
    val reasonText = when (snap.winReason) {
        WinReason.DESTROYED -> "دُمرت القلعة بالكامل"
        WinReason.TIME_UP -> "انتهى الوقت (الأعلى صحة يفوز)"
        WinReason.OPPONENT_LEFT -> "غادر الخصم الغرفة"
        WinReason.NONE -> ""
    }
    val myRematch = if (state.localTeam == Team.LEFT) snap.leftRematch else snap.rightRematch
    val isMulti = state.mode != AppMode.SINGLE_PLAYER

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F172A).copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1E293B))
                .border(2.dp, headlineColor, RoundedCornerShape(22.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = headline,
                color = headlineColor,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (reasonText.isNotEmpty()) {
                Text(
                    text = reasonText,
                    color = Color(0xFFE2E8F0),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF0F172A))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "الأزرق: ${snap.leftHp}",
                    color = Color(0xFF60A5FA),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(text = "|", color = Color(0xFF475569))
                Text(
                    text = "الأحمر: ${snap.rightHp}",
                    color = Color(0xFFF87171),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            if (isMulti && myRematch) {
                Text(
                    text = "بانتظار موافقة الخصم على إعادة اللعب...",
                    color = Color(0xFFFDE68A),
                    fontSize = 12.5.sp
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (snap.winReason != WinReason.OPPONENT_LEFT && (!isMulti || state.peerConnected)) {
                    Button(
                        onClick = onRematch,
                        enabled = !myRematch,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = if (myRematch) "بانتظار الخصم..." else "إعادة اللعب",
                            color = Color(0xFF0F172A),
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                OutlinedButton(
                    onClick = onExit,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("القائمة الرئيسية", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
