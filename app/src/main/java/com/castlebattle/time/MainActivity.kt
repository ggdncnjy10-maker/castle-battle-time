package com.castlebattle.time

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.castlebattle.time.game.GameEngine
import com.castlebattle.time.game.GameSnapshot
import com.castlebattle.time.game.LevelRepository
import com.castlebattle.time.game.SoundManager
import com.castlebattle.time.net.LanMultiplayerManager
import com.castlebattle.time.net.LanPhase
import com.castlebattle.time.net.LanRole
import com.castlebattle.time.ui.BattleScreen
import com.castlebattle.time.ui.CountdownOverlay
import com.castlebattle.time.ui.GuestJoinScreen
import com.castlebattle.time.ui.HostWaitingScreen
import com.castlebattle.time.ui.LevelSelectScreen
import com.castlebattle.time.ui.LobbyScreen
import com.castlebattle.time.ui.MultiplayerChoiceScreen
import com.castlebattle.time.ui.RtlRoot
import com.castlebattle.time.ui.theme.CastleBattleTheme

private enum class AppScreen {
    LOBBY,
    LEVEL_SELECT,
    MP_CHOICE,
    MP_HOST,
    MP_GUEST,
    BATTLE
}

class MainActivity : ComponentActivity() {

    private lateinit var levelRepo: LevelRepository
    private val engine = GameEngine()
    private val lan = LanMultiplayerManager()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Immersive fullscreen landscape
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        levelRepo = LevelRepository(applicationContext)
        val allLevels = levelRepo.getLevels()
        val duelLevels = levelRepo.getDuelLevels()
        val lobbyBg = levelRepo.getBackgroundBitmap("lobby_bg")

        // Sound effects from engine events
        engine.onCaptureEvent = { _, _ -> SoundManager.capture() }
        engine.onLaserEvent = { SoundManager.laser() }

        setContent {
            CastleBattleTheme {
                RtlRoot {
                    var screen by remember { mutableStateOf(AppScreen.LOBBY) }
                    var muted by remember { mutableStateOf(false) }
                    var sendPct by remember { mutableFloatStateOf(0.5f) }
                    var isMultiplayer by remember { mutableStateOf(false) }
                    var snapshot by remember { mutableStateOf(GameSnapshot()) }
                    val lanState by lan.state.collectAsState()

                    val myPlayerId = if (isMultiplayer && lanState.role == LanRole.GUEST) 1 else 0

                    // Wire LAN callbacks safely
                    LaunchedEffect(Unit) {
                        engine.onMatchEnd = { w ->
                            if (w == myPlayerId) SoundManager.victory() else SoundManager.defeat()
                        }
                        lan.provideSnapshotJson = {
                            if (screen == AppScreen.BATTLE) engine.buildSnapshot().toJson() else null
                        }
                        lan.onRemoteAction = { act, payload ->
                            // Host ONLY applies guest actions authoritatively
                            if (lan.state.value.role == LanRole.HOST) {
                                when (act) {
                                    "send" -> engine.sendTroops(
                                        player = 1,
                                        fromId = payload.optInt("from", -1),
                                        toId = payload.optInt("to", -1),
                                        pct = payload.optDouble("pct", 0.5).toFloat()
                                    )
                                    "upgrade" -> engine.upgradeNode(
                                        player = 1,
                                        nodeId = payload.optInt("node", -1)
                                    )
                                }
                            }
                        }
                        lan.onRemoteSnapshot = { snapJson ->
                            // Guest ONLY applies host snapshot (never simulates locally!)
                            if (lan.state.value.role == LanRole.GUEST) {
                                engine.applyRemoteSnapshot(snapJson)
                                snapshot = engine.buildSnapshot()
                            }
                        }
                        lan.onStartMatch = { levelId ->
                            val lv = allLevels.firstOrNull { it.id == levelId } ?: duelLevels.first()
                            isMultiplayer = true
                            engine.startMatch(lv, multiplayer = true)
                            snapshot = engine.buildSnapshot()
                            SoundManager.countdown(finalGo = true)
                            screen = AppScreen.BATTLE
                        }
                        lan.onPauseStateChanged = { paused, reason ->
                            engine.setPaused(paused, reason)
                            snapshot = engine.buildSnapshot()
                        }
                    }

                    // Play countdown beeps
                    LaunchedEffect(lanState.phase, lanState.countdownSec) {
                        if (lanState.phase == LanPhase.COUNTDOWN && lanState.countdownSec > 0) {
                            SoundManager.countdown(finalGo = false)
                        }
                    }

                    // 60 Hz simulation loop (for Single-Player AND LAN Host ONLY)
                    LaunchedEffect(screen, isMultiplayer, lanState.role) {
                        if (screen != AppScreen.BATTLE) return@LaunchedEffect
                        if (isMultiplayer && lanState.role == LanRole.GUEST) return@LaunchedEffect

                        var lastNanos = 0L
                        while (true) {
                            withFrameNanos { now ->
                                if (lastNanos != 0L) {
                                    val dt = (now - lastNanos) / 1_000_000_000f
                                    engine.step(dt)
                                    snapshot = engine.buildSnapshot()
                                }
                                lastNanos = now
                            }
                        }
                    }

                    val exitToLobby = {
                        if (isMultiplayer) {
                            lan.leaveAndClose()
                            isMultiplayer = false
                        }
                        screen = AppScreen.LOBBY
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        when (screen) {
                            AppScreen.LOBBY -> LobbyScreen(
                                lobbyBg = lobbyBg,
                                muted = muted,
                                onToggleMute = {
                                    muted = !muted
                                    SoundManager.muted = muted
                                    SoundManager.click()
                                },
                                onSinglePlayer = {
                                    SoundManager.click()
                                    screen = AppScreen.LEVEL_SELECT
                                },
                                onMultiplayer = {
                                    SoundManager.click()
                                    screen = AppScreen.MP_CHOICE
                                }
                            )

                            AppScreen.LEVEL_SELECT -> LevelSelectScreen(
                                levels = allLevels,
                                onBack = {
                                    SoundManager.click()
                                    screen = AppScreen.LOBBY
                                },
                                onSelectLevel = { lv ->
                                    SoundManager.click()
                                    isMultiplayer = false
                                    engine.startMatch(lv, multiplayer = false)
                                    snapshot = engine.buildSnapshot()
                                    screen = AppScreen.BATTLE
                                }
                            )

                            AppScreen.MP_CHOICE -> MultiplayerChoiceScreen(
                                onBack = {
                                    SoundManager.click()
                                    screen = AppScreen.LOBBY
                                },
                                onCreateRoom = { hostName ->
                                    SoundManager.click()
                                    isMultiplayer = true
                                    lan.startHost(hostName, duelLevels.first().id)
                                    screen = AppScreen.MP_HOST
                                },
                                onJoinRoom = { guestName ->
                                    SoundManager.click()
                                    isMultiplayer = true
                                    lan.discoverHostAndJoin(guestName)
                                    screen = AppScreen.MP_GUEST
                                }
                            )

                            AppScreen.MP_HOST -> HostWaitingScreen(
                                lanState = lanState,
                                duelLevels = duelLevels,
                                onRefreshIp = { lan.refreshLocalIps() },
                                onSelectLevel = { lvlId -> lan.selectLevelAsHost(lvlId) },
                                onStartCountdown = { lan.startHostCountdown() },
                                onExit = exitToLobby
                            )

                            AppScreen.MP_GUEST -> GuestJoinScreen(
                                lanState = lanState,
                                onAutoDiscover = { lan.discoverHostAndJoin(lanState.guestName) },
                                onManualJoin = { input -> lan.joinByIpOrCode(input, lanState.guestName) },
                                onToggleReady = { ready -> lan.sendGuestReady(ready) },
                                onExit = exitToLobby
                            )

                            AppScreen.BATTLE -> {
                                val bgBmp = remember(snapshot.bgImage) {
                                    levelRepo.getBackgroundBitmap(snapshot.bgImage)
                                }
                                BattleScreen(
                                    snapshot = snapshot,
                                    fxBursts = engine.fxBursts.toList(),
                                    bgBitmap = bgBmp,
                                    myPlayerId = myPlayerId,
                                    sendPct = sendPct,
                                    isMultiplayer = isMultiplayer,
                                    lanState = lanState,
                                    neighborLookup = { engine.getNeighbors(it) },
                                    onChangeSendPct = {
                                        SoundManager.click()
                                        sendPct = it
                                    },
                                    onSendTroops = { fromId, toId ->
                                        SoundManager.dispatch()
                                        if (isMultiplayer && lanState.role == LanRole.GUEST) {
                                            lan.sendAction("send", fromId = fromId, toId = toId, pct = sendPct)
                                        } else {
                                            engine.sendTroops(myPlayerId, fromId, toId, sendPct)
                                        }
                                    },
                                    onUpgradeNode = { nodeId ->
                                        SoundManager.upgrade()
                                        if (isMultiplayer && lanState.role == LanRole.GUEST) {
                                            lan.sendAction("upgrade", nodeId = nodeId)
                                        } else {
                                            engine.upgradeNode(myPlayerId, nodeId)
                                        }
                                    },
                                    onPauseToggle = {
                                        val isPaused = snapshot.status == "paused"
                                        engine.setPaused(!isPaused)
                                        snapshot = engine.buildSnapshot()
                                    },
                                    onExitToLobby = exitToLobby
                                )
                            }
                        }

                        // Synchronized countdown overlay on both Host & Guest phones
                        if (lanState.phase == LanPhase.COUNTDOWN) {
                            CountdownOverlay(seconds = lanState.countdownSec)
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        lan.stopAll()
    }
}
