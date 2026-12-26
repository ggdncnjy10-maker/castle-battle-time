package com.castlebattle.game

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.random.Random

/**
 * Single coordinator connecting UI state, GameEngine, SoundEffects, HostServer, and GuestClient.
 * All GameEngine mutations happen strictly on the main thread loop.
 */
class GameController(context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = context.getSharedPreferences("castle_battle_prefs", Context.MODE_PRIVATE)
    private val clientId: String = prefs.getString("client_id", null) ?: UUID.randomUUID().toString().also {
        prefs.edit().putString("client_id", it).apply()
    }

    val sound = SoundEffects()
    val engine = GameEngine()

    val uiState = mutableStateOf(MatchUiState())
    val showJoinDialog = mutableStateOf(false)
    val joinInputText = mutableStateOf("")
    val joinErrorText = mutableStateOf("")
    val isJoining = mutableStateOf(false)

    // Visual FX state read by Compose Canvas at 60fps
    val particles = mutableStateListOf<Particle>()
    val floatingTexts = mutableStateListOf<FloatingText>()
    val leftCastleShake = mutableStateOf(0f)
    val rightCastleShake = mutableStateOf(0f)
    val visualTimeSec = mutableStateOf(0f)

    // Smooth horizontal interpolation cache for Guest snapshots
    private val interpolatedX = HashMap<Int, Float>()
    private var lastProcessedEventSeq = 0
    private var lastCountdownInt = -1
    private var lastGamePhase: GamePhase = GamePhase.WAITING
    private var nextFloatingId = 1

    private var hostServer: HostServer? = null
    private var guestClient: GuestClient? = null
    private var currentRoomId: String = ""
    private var lastSnapshotSentMs = 0L
    private var lastTickMs = 0L
    private var localSpawnCdClient = 0f

    private val pendingGuestSpawns = ConcurrentLinkedQueue<UnitType>()

    // Preview engine for lively animated main menu background
    private val menuPreviewEngine = GameEngine(Random(42))
    private var menuPreviewSpawnTimer = 0f

    init {
        menuPreviewEngine.startCountdown(0f)
        menuPreviewEngine.step(0.016f)
        menuPreviewEngine.requestSpawn(Team.LEFT, UnitType.SWORDSMAN, ignoreCooldown = true)
        menuPreviewEngine.requestSpawn(Team.RIGHT, UnitType.SWORDSMAN, ignoreCooldown = true)
    }

    fun getDisplayX(unit: UnitSnapshot): Float {
        return if (uiState.value.mode == AppMode.MULTI_GUEST) {
            interpolatedX[unit.id] ?: unit.x
        } else {
            unit.x
        }
    }

    fun toggleMute() {
        val next = !sound.muted
        sound.muted = next
        uiState.value = uiState.value.copy(muted = next)
    }

    fun setDifficulty(difficulty: BotDifficulty) {
        uiState.value = uiState.value.copy(difficulty = difficulty)
    }

    fun openJoinDialog() {
        joinErrorText.value = ""
        isJoining.value = false
        showJoinDialog.value = true
    }

    fun dismissJoinDialog() {
        if (isJoining.value && uiState.value.mode == AppMode.MENU) {
            guestClient?.stop()
            guestClient = null
        }
        isJoining.value = false
        joinErrorText.value = ""
        showJoinDialog.value = false
    }

    fun onQrScanned(rawPayload: String) {
        val parsed = NetworkUtils.parseJoinInput(rawPayload)
        if (parsed == null) {
            joinErrorText.value = "رمز QR غير صالح للعبة معركة القلاع."
            return
        }
        joinInputText.value = parsed.hostIp
        joinErrorText.value = ""
        joinByRawInput(rawPayload)
    }

    fun onQrScanCancelled(message: String = "") {
        if (message.isNotBlank()) {
            joinErrorText.value = message
        }
    }

    fun startSinglePlayer() {
        stopNetworking()
        resetVisualFx()
        engine.startCountdown(GameConstants.COUNTDOWN_DURATION_SEC)
        lastCountdownInt = -1
        lastGamePhase = engine.phase
        uiState.value = uiState.value.copy(
            mode = AppMode.SINGLE_PLAYER,
            localTeam = Team.LEFT,
            snapshot = engine.buildSnapshot(),
            spawnCooldownLeft = 0f,
            statusMessage = "",
            errorBanner = "",
            reconnecting = false,
            peerConnected = false
        )
    }

    fun startHostRoom() {
        stopNetworking()
        resetVisualFx()
        currentRoomId = NetworkUtils.generateRoomId()
        val ips = NetworkUtils.detectLanIpv4Addresses()
        val chosenIp = ips.firstOrNull() ?: ""
        val code = if (chosenIp.isNotEmpty()) NetworkUtils.encodeIpToShortCode(chosenIp) else ""
        val qr = if (chosenIp.isNotEmpty()) NetworkUtils.buildQrPayload(chosenIp, NetworkConstants.PORT, currentRoomId) else ""

        engine.resetForWaiting()
        lastCountdownInt = -1
        lastGamePhase = engine.phase
        pendingGuestSpawns.clear()

        val server = HostServer(
            port = NetworkConstants.PORT,
            roomId = currentRoomId,
            onGuestConnected = { resumed ->
                mainHandler.post {
                    if (uiState.value.mode != AppMode.MULTI_HOST) return@post
                    if (resumed && engine.phase == GamePhase.PAUSED) {
                        engine.resumeWithCountdown(GameConstants.RESUME_COUNTDOWN_SEC)
                    } else if (!resumed) {
                        resetVisualFx()
                        engine.startCountdown(GameConstants.COUNTDOWN_DURATION_SEC)
                    }
                    lastCountdownInt = -1
                    val snap = engine.buildSnapshot()
                    hostServer?.sendSnapshot(snap)
                    lastSnapshotSentMs = System.currentTimeMillis()
                    uiState.value = uiState.value.copy(
                        peerConnected = true,
                        snapshot = snap,
                        statusMessage = if (resumed) "تمت إعادة اتصال الخصم!" else "انضم الخصم! تستعد المعركة...",
                        errorBanner = ""
                    )
                }
            },
            onGuestSpawn = { unitType ->
                pendingGuestSpawns.add(unitType)
            },
            onGuestRematch = {
                mainHandler.post {
                    if (uiState.value.mode != AppMode.MULTI_HOST) return@post
                    if (engine.phase == GamePhase.GAME_OVER) {
                        engine.rightRematch = true
                        if (engine.leftRematch && engine.rightRematch) {
                            resetVisualFx()
                            engine.startCountdown(GameConstants.COUNTDOWN_DURATION_SEC)
                            lastCountdownInt = -1
                        }
                        val snap = engine.buildSnapshot()
                        hostServer?.sendSnapshot(snap)
                        uiState.value = uiState.value.copy(snapshot = snap)
                    }
                }
            },
            onGuestLeft = {
                mainHandler.post {
                    if (uiState.value.mode != AppMode.MULTI_HOST) return@post
                    if (engine.phase == GamePhase.WAITING) {
                        uiState.value = uiState.value.copy(peerConnected = false)
                    } else if (engine.phase != GamePhase.GAME_OVER) {
                        engine.forceOpponentLeft(Team.RIGHT)
                        val snap = engine.buildSnapshot()
                        uiState.value = uiState.value.copy(
                            peerConnected = false,
                            snapshot = snap,
                            errorBanner = "غادر اللاعب الثاني الغرفة."
                        )
                    } else {
                        uiState.value = uiState.value.copy(
                            peerConnected = false,
                            errorBanner = "غادر اللاعب الثاني الغرفة."
                        )
                    }
                }
            },
            onGuestDisconnected = {
                mainHandler.post {
                    if (uiState.value.mode != AppMode.MULTI_HOST) return@post
                    if (engine.phase == GamePhase.PLAYING || engine.phase == GamePhase.COUNTDOWN) {
                        engine.pause("PEER_DISCONNECTED")
                        uiState.value = uiState.value.copy(
                            peerConnected = false,
                            snapshot = engine.buildSnapshot(),
                            statusMessage = "انقطع اتصال الخصم — بانتظار إعادة الاتصال..."
                        )
                    } else {
                        uiState.value = uiState.value.copy(peerConnected = false)
                    }
                }
            },
            onError = { msg ->
                mainHandler.post {
                    uiState.value = uiState.value.copy(errorBanner = msg)
                }
            }
        )
        hostServer = server
        server.start()

        uiState.value = uiState.value.copy(
            mode = AppMode.MULTI_HOST,
            localTeam = Team.LEFT,
            snapshot = engine.buildSnapshot(),
            spawnCooldownLeft = 0f,
            hostIps = ips,
            selectedHostIp = chosenIp,
            joinCode = code,
            qrPayload = qr,
            port = NetworkConstants.PORT,
            peerConnected = false,
            reconnecting = false,
            reconnectAttempt = 0,
            statusMessage = if (ips.isEmpty()) "لم يُكتشف اتصال Wi-Fi أو نقطة اتصال" else "بانتظار انضمام اللاعب الثاني...",
            errorBanner = ""
        )
    }

    fun selectHostIp(ip: String) {
        if (uiState.value.mode != AppMode.MULTI_HOST) return
        val code = NetworkUtils.encodeIpToShortCode(ip)
        val qr = NetworkUtils.buildQrPayload(ip, NetworkConstants.PORT, currentRoomId)
        uiState.value = uiState.value.copy(
            selectedHostIp = ip,
            joinCode = code,
            qrPayload = qr
        )
    }

    fun refreshHostNetwork() {
        if (uiState.value.mode != AppMode.MULTI_HOST) return
        val ips = NetworkUtils.detectLanIpv4Addresses()
        val chosen = if (uiState.value.selectedHostIp in ips) uiState.value.selectedHostIp else (ips.firstOrNull() ?: "")
        val code = if (chosen.isNotEmpty()) NetworkUtils.encodeIpToShortCode(chosen) else ""
        val qr = if (chosen.isNotEmpty()) NetworkUtils.buildQrPayload(chosen, NetworkConstants.PORT, currentRoomId) else ""
        uiState.value = uiState.value.copy(
            hostIps = ips,
            selectedHostIp = chosen,
            joinCode = code,
            qrPayload = qr,
            statusMessage = if (ips.isEmpty()) "لم يُكتشف اتصال Wi-Fi أو نقطة اتصال" else "بانتظار انضمام اللاعب الثاني..."
        )
    }

    fun autoDiscoverAndJoin() {
        if (isJoining.value) return
        joinErrorText.value = ""
        isJoining.value = true
        Thread({
            val found = NetworkUtils.discoverHostOnLan(timeoutMs = 2600L)
            mainHandler.post {
                if (!showJoinDialog.value && uiState.value.mode == AppMode.MENU) {
                    isJoining.value = false
                    return@post
                }
                if (found != null) {
                    joinInputText.value = found.hostIp
                    isJoining.value = false
                    joinByRawInput("${found.hostIp}:${found.port}")
                } else {
                    isJoining.value = false
                    joinErrorText.value = "لم يُعثر على غرفة تلقائيًا. تأكد أن الجوالين على نفس الشبكة أو نقطة الاتصال، أو امسح QR / أدخل IP يدويًا."
                }
            }
        }, "CastleLanDiscover").start()
    }

    fun joinByRawInput(rawInput: String) {
        val endpoint = NetworkUtils.parseJoinInput(rawInput)
        if (endpoint == null) {
            joinErrorText.value = "أدخل عنوان IP صحيحًا (مثل 192.168.43.1) أو الرمز القصير الصحيح."
            return
        }
        joinErrorText.value = ""
        isJoining.value = true
        guestClient?.stop()

        val client = GuestClient(
            hostIp = endpoint.hostIp,
            port = endpoint.port,
            clientId = clientId,
            roomId = endpoint.roomId,
            onConnected = { resumed ->
                mainHandler.post {
                    isJoining.value = false
                    showJoinDialog.value = false
                    if (!resumed) resetVisualFx()
                    uiState.value = uiState.value.copy(
                        mode = AppMode.MULTI_GUEST,
                        localTeam = Team.RIGHT,
                        selectedHostIp = endpoint.hostIp,
                        port = endpoint.port,
                        peerConnected = true,
                        reconnecting = false,
                        reconnectAttempt = 0,
                        errorBanner = "",
                        statusMessage = if (resumed) "تمت إعادة الاتصال!" else "متصل! بانتظار بدء المعركة..."
                    )
                }
            },
            onSnapshot = { snap ->
                mainHandler.post {
                    if (uiState.value.mode != AppMode.MULTI_GUEST) return@post
                    handleGuestSnapshot(snap)
                }
            },
            onReconnecting = { attempt ->
                mainHandler.post {
                    if (uiState.value.mode != AppMode.MULTI_GUEST) return@post
                    val currentSnap = uiState.value.snapshot
                    uiState.value = uiState.value.copy(
                        peerConnected = false,
                        reconnecting = true,
                        reconnectAttempt = attempt,
                        snapshot = if (currentSnap.phase != GamePhase.GAME_OVER) {
                            currentSnap.copy(phase = GamePhase.PAUSED, pauseReason = "RECONNECTING")
                        } else currentSnap,
                        statusMessage = "انقطع الاتصال بالمضيف — محاولة إعادة الاتصال رقم $attempt..."
                    )
                }
            },
            onHostLeft = { reason ->
                mainHandler.post {
                    isJoining.value = false
                    if (reason == "ROOM_FULL") {
                        joinErrorText.value = "الغرفة ممتلئة بلاعبين بالفعل."
                        if (uiState.value.mode == AppMode.MULTI_GUEST) {
                            leaveToMenu()
                        }
                        return@post
                    }
                    val snap = uiState.value.snapshot
                    uiState.value = uiState.value.copy(
                        peerConnected = false,
                        reconnecting = false,
                        snapshot = snap.copy(
                            phase = GamePhase.GAME_OVER,
                            winner = Team.RIGHT,
                            isDraw = false,
                            winReason = WinReason.OPPONENT_LEFT
                        ),
                        errorBanner = "غادر المضيف الغرفة."
                    )
                }
            },
            onConnectFailed = { msg ->
                mainHandler.post {
                    isJoining.value = false
                    joinErrorText.value = msg
                    if (uiState.value.mode == AppMode.MULTI_GUEST) {
                        uiState.value = uiState.value.copy(
                            peerConnected = false,
                            reconnecting = false,
                            errorBanner = msg
                        )
                    }
                }
            }
        )
        guestClient = client
        client.connect()
    }

    fun retryReconnectNow() {
        guestClient?.triggerRetryNow()
    }

    fun spawnUnit(type: UnitType) {
        val state = uiState.value
        val snap = state.snapshot
        if (snap.phase != GamePhase.PLAYING) return

        when (state.mode) {
            AppMode.SINGLE_PLAYER -> {
                if (engine.requestSpawn(Team.LEFT, type)) {
                    processEvents(engine.buildSnapshot().recentEvents)
                    uiState.value = uiState.value.copy(
                        snapshot = engine.buildSnapshot(),
                        spawnCooldownLeft = engine.getSpawnCooldown(Team.LEFT)
                    )
                }
            }
            AppMode.MULTI_HOST -> {
                if (engine.requestSpawn(Team.LEFT, type)) {
                    val updated = engine.buildSnapshot()
                    processEvents(updated.recentEvents)
                    hostServer?.sendSnapshot(updated)
                    uiState.value = uiState.value.copy(
                        snapshot = updated,
                        spawnCooldownLeft = engine.getSpawnCooldown(Team.LEFT)
                    )
                }
            }
            AppMode.MULTI_GUEST -> {
                // Guest never computes outcome locally — only sends action to Host!
                if (localSpawnCdClient <= 0f && snap.rightGold >= type.cost) {
                    localSpawnCdClient = GameConstants.SPAWN_COOLDOWN_SEC
                    guestClient?.sendSpawn(type)
                    uiState.value = uiState.value.copy(spawnCooldownLeft = localSpawnCdClient)
                }
            }
            AppMode.MENU -> Unit
        }
    }

    fun requestRematch() {
        val state = uiState.value
        when (state.mode) {
            AppMode.SINGLE_PLAYER -> startSinglePlayer()
            AppMode.MULTI_HOST -> {
                if (engine.phase != GamePhase.GAME_OVER) return
                if (!state.peerConnected) {
                    uiState.value = state.copy(errorBanner = "الخصم غير متصل حاليًا.")
                    return
                }
                engine.leftRematch = true
                if (engine.leftRematch && engine.rightRematch) {
                    resetVisualFx()
                    engine.startCountdown(GameConstants.COUNTDOWN_DURATION_SEC)
                    lastCountdownInt = -1
                }
                val snap = engine.buildSnapshot()
                hostServer?.sendSnapshot(snap)
                uiState.value = uiState.value.copy(snapshot = snap)
            }
            AppMode.MULTI_GUEST -> {
                if (state.snapshot.phase != GamePhase.GAME_OVER) return
                guestClient?.sendRematch()
            }
            AppMode.MENU -> Unit
        }
    }

    fun leaveToMenu() {
        stopNetworking()
        resetVisualFx()
        uiState.value = uiState.value.copy(
            mode = AppMode.MENU,
            snapshot = GameSnapshot(),
            spawnCooldownLeft = 0f,
            peerConnected = false,
            reconnecting = false,
            reconnectAttempt = 0,
            statusMessage = "",
            errorBanner = ""
        )
    }

    fun onFrame(nowMs: Long) {
        if (lastTickMs == 0L) {
            lastTickMs = nowMs
            return
        }
        val dt = ((nowMs - lastTickMs) / 1000f).coerceIn(0f, 0.05f)
        lastTickMs = nowMs
        visualTimeSec.value += dt

        updateVisualEffects(dt)

        when (uiState.value.mode) {
            AppMode.MENU -> tickMenuPreview(dt)
            AppMode.SINGLE_PLAYER -> tickSinglePlayer(dt)
            AppMode.MULTI_HOST -> tickHost(nowMs, dt)
            AppMode.MULTI_GUEST -> tickGuest(dt)
        }
    }

    private fun tickMenuPreview(dt: Float) {
        menuPreviewSpawnTimer -= dt
        if (menuPreviewSpawnTimer <= 0f) {
            menuPreviewSpawnTimer = 2.1f
            val types = UnitType.entries
            menuPreviewEngine.requestSpawn(Team.LEFT, types.random(), ignoreCooldown = true)
            menuPreviewEngine.requestSpawn(Team.RIGHT, types.random(), ignoreCooldown = true)
        }
        menuPreviewEngine.step(dt)
        if (menuPreviewEngine.phase == GamePhase.GAME_OVER) {
            menuPreviewEngine.startCountdown(0f)
            menuPreviewEngine.step(0.016f)
        }
        val snap = menuPreviewEngine.buildSnapshot()
        processEvents(snap.recentEvents, silent = true)
        uiState.value = uiState.value.copy(snapshot = snap)
    }

    private fun tickSinglePlayer(dt: Float) {
        val prevPhase = engine.phase
        engine.step(dt, enableAi = true, difficulty = uiState.value.difficulty)
        val snap = engine.buildSnapshot()
        handlePhaseAudio(prevPhase, snap)
        processEvents(snap.recentEvents)
        uiState.value = uiState.value.copy(
            snapshot = snap,
            spawnCooldownLeft = engine.getSpawnCooldown(Team.LEFT)
        )
    }

    private fun tickHost(nowMs: Long, dt: Float) {
        hostServer?.checkTimeout()

        // Drain queued guest spawn actions safely on main thread
        while (true) {
            val unit = pendingGuestSpawns.poll() ?: break
            engine.requestSpawn(Team.RIGHT, unit)
        }

        val prevPhase = engine.phase
        engine.step(dt, enableAi = false)
        val snap = engine.buildSnapshot()
        handlePhaseAudio(prevPhase, snap)
        processEvents(snap.recentEvents)

        val phaseChanged = prevPhase != snap.phase
        if (phaseChanged || (nowMs - lastSnapshotSentMs) >= NetworkConstants.SNAPSHOT_INTERVAL_MS) {
            hostServer?.sendSnapshot(snap)
            lastSnapshotSentMs = nowMs
        }

        uiState.value = uiState.value.copy(
            snapshot = snap,
            spawnCooldownLeft = engine.getSpawnCooldown(Team.LEFT)
        )
    }

    private fun tickGuest(dt: Float) {
        if (localSpawnCdClient > 0f) {
            localSpawnCdClient = (localSpawnCdClient - dt).coerceAtLeast(0f)
        }
        val snap = uiState.value.snapshot
        // Smoothly interpolate unit X positions between 15Hz host snapshots
        val aliveIds = HashSet<Int>(snap.units.size)
        for (u in snap.units) {
            aliveIds.add(u.id)
            val cur = interpolatedX[u.id]
            if (cur == null || abs(u.x - cur) > 90f) {
                interpolatedX[u.id] = u.x
            } else {
                val lerpFactor = (dt * 18f).coerceIn(0f, 1f)
                interpolatedX[u.id] = cur + (u.x - cur) * lerpFactor
            }
        }
        interpolatedX.keys.retainAll(aliveIds)

        if (uiState.value.spawnCooldownLeft != localSpawnCdClient) {
            uiState.value = uiState.value.copy(spawnCooldownLeft = localSpawnCdClient)
        }
    }

    private fun handleGuestSnapshot(snap: GameSnapshot) {
        val prevPhase = lastGamePhase
        handlePhaseAudio(prevPhase, snap)
        processEvents(snap.recentEvents)
        lastGamePhase = snap.phase
        uiState.value = uiState.value.copy(
            snapshot = snap,
            peerConnected = true,
            reconnecting = false,
            reconnectAttempt = 0
        )
    }

    private fun handlePhaseAudio(prevPhase: GamePhase, snap: GameSnapshot) {
        if (snap.phase == GamePhase.COUNTDOWN) {
            val secInt = ceil(snap.countdownSec.toDouble()).toInt().coerceAtLeast(0)
            if (secInt in 1..3 && secInt != lastCountdownInt) {
                lastCountdownInt = secInt
                sound.playCountdownTick()
            }
        }
        if (prevPhase == GamePhase.COUNTDOWN && snap.phase == GamePhase.PLAYING) {
            lastCountdownInt = -1
            sound.playGo()
        }
        if (prevPhase != GamePhase.GAME_OVER && snap.phase == GamePhase.GAME_OVER) {
            if (snap.winner == uiState.value.localTeam) {
                sound.playVictory()
            } else if (!snap.isDraw) {
                sound.playDefeat()
            }
        }
        lastGamePhase = snap.phase
    }

    private fun processEvents(events: List<FxEvent>, silent: Boolean = false) {
        for (ev in events) {
            if (ev.seq <= lastProcessedEventSeq) continue
            lastProcessedEventSeq = ev.seq

            when (ev.type) {
                FxEventType.UNIT_SPAWN -> {
                    if (!silent && ev.team == uiState.value.localTeam) {
                        sound.playSpawn()
                    }
                    spawnBurst(ev.x, -12f, 5, if (ev.team == Team.LEFT) 0xFF60A5FA else 0xFFF87171)
                }
                FxEventType.ARROW_FIRE -> {
                    if (!silent) sound.playArrowFire()
                }
                FxEventType.MELEE_HIT -> {
                    if (!silent) sound.playSwordHit()
                    spawnBurst(ev.x, -22f, 4, 0xFFFFF59D)
                    if (ev.value > 0 && floatingTexts.size < 18) {
                        floatingTexts.add(FloatingText(nextFloatingId++, "-${ev.value}", ev.x, ev.lane, colorArgb = 0xFFFFFFFF))
                    }
                }
                FxEventType.ARROW_HIT -> {
                    if (!silent) sound.playSwordHit()
                    spawnBurst(ev.x, -24f, 4, 0xFFFDE047)
                    if (ev.value > 0 && floatingTexts.size < 18) {
                        floatingTexts.add(FloatingText(nextFloatingId++, "-${ev.value}", ev.x, ev.lane, colorArgb = 0xFFFDE047))
                    }
                }
                FxEventType.CASTLE_HIT -> {
                    if (!silent) sound.playCastleHit()
                    if (ev.team == Team.LEFT) leftCastleShake.value = 1f else rightCastleShake.value = 1f
                    spawnBurst(ev.x, -30f, 8, 0xFFFDBA74)
                    if (ev.value > 0 && floatingTexts.size < 18) {
                        floatingTexts.add(FloatingText(nextFloatingId++, "-${ev.value}", ev.x, -0.35f, colorArgb = 0xFFFCA5A5))
                    }
                }
                FxEventType.UNIT_DEATH -> {
                    spawnBurst(ev.x, -18f, 9, if (ev.team == Team.LEFT) 0xFF93C5FD else 0xFFFCA5A5)
                }
            }
        }
    }

    private fun spawnBurst(x: Float, yOffset: Float, count: Int, colorArgb: Long) {
        if (particles.size > 90) return
        repeat(count) {
            particles.add(
                Particle(
                    x = x,
                    yOffset = yOffset,
                    vx = (Random.nextFloat() * 2f - 1f) * 65f,
                    vy = -20f - Random.nextFloat() * 55f,
                    size = 3.5f + Random.nextFloat() * 4.5f,
                    duration = 0.28f + Random.nextFloat() * 0.25f,
                    colorArgb = colorArgb
                )
            )
        }
    }

    private fun updateVisualEffects(dt: Float) {
        if (leftCastleShake.value > 0f) leftCastleShake.value = (leftCastleShake.value - dt * 4.5f).coerceAtLeast(0f)
        if (rightCastleShake.value > 0f) rightCastleShake.value = (rightCastleShake.value - dt * 4.5f).coerceAtLeast(0f)

        var i = particles.size - 1
        while (i >= 0) {
            val p = particles[i]
            p.age += dt
            if (p.age >= p.duration) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.yOffset += p.vy * dt
                p.vy += 120f * dt
            }
            i--
        }

        var j = floatingTexts.size - 1
        while (j >= 0) {
            val ft = floatingTexts[j]
            ft.age += dt
            if (ft.age >= ft.duration) {
                floatingTexts.removeAt(j)
            }
            j--
        }
    }

    private fun resetVisualFx() {
        particles.clear()
        floatingTexts.clear()
        interpolatedX.clear()
        leftCastleShake.value = 0f
        rightCastleShake.value = 0f
        lastProcessedEventSeq = 0
        localSpawnCdClient = 0f
    }

    private fun stopNetworking() {
        hostServer?.sendByeAndStop("HOST_LEFT")
        hostServer = null
        guestClient?.leaveAndStop()
        guestClient = null
        pendingGuestSpawns.clear()
    }

    fun release() {
        stopNetworking()
    }
}
