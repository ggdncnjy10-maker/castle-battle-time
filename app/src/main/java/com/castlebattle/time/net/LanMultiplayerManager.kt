package com.castlebattle.time.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

enum class LanRole { NONE, HOST, GUEST }

enum class LanPhase {
    IDLE,
    HOST_WAITING,
    GUEST_SEARCHING,
    GUEST_WAITING,
    COUNTDOWN,
    PLAYING,
    RECONNECTING,
    DISCONNECTED
}

data class LanUiState(
    val role: LanRole = LanRole.NONE,
    val phase: LanPhase = LanPhase.IDLE,
    val localIp: String = "",
    val ipCandidates: List<String> = emptyList(),
    val joinCode: String = "",
    val connectedHostIp: String = "",
    val hostName: String = "المضيف",
    val guestName: String = "الضيف",
    val hostReady: Boolean = true,
    val guestReady: Boolean = false,
    val selectedLevelId: Int = 1,
    val countdownSec: Int = 0,
    val statusMessage: String = "",
    val reconnectAttempt: Int = 0,
    val maxReconnectAttempts: Int = 5
)

/**
 * Fully offline TCP + UDP-discovery LAN multiplayer engine.
 * - Host opens ServerSocket on port 7777 and is the single source of truth.
 * - Host sends state snapshots 15 times per second (every ~66ms).
 * - Guest sends only actions (send/upgrade) and renders snapshots from host.
 */
class LanMultiplayerManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(LanUiState())
    val state: StateFlow<LanUiState> = _state

    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var udpSocket: DatagramSocket? = null
    private var writer: BufferedWriter? = null

    private var acceptJob: Job? = null
    private var readJob: Job? = null
    private var udpJob: Job? = null
    private var heartbeatJob: Job? = null
    private var snapshotJob: Job? = null
    private var countdownJob: Job? = null
    private var reconnectJob: Job? = null

    @Volatile
    private var lastPongMs: Long = 0L

    @Volatile
    private var intentionalClose: Boolean = false

    // Callbacks wired by GameController / MainActivity
    var onRemoteAction: ((type: String, payload: JSONObject) -> Unit)? = null
    var onRemoteSnapshot: ((snapshot: JSONObject) -> Unit)? = null
    var onStartMatch: ((levelId: Int) -> Unit)? = null
    var onPauseStateChanged: ((paused: Boolean, reason: String) -> Unit)? = null
    var provideSnapshotJson: (() -> JSONObject?)? = null

    fun refreshLocalIps(): List<String> {
        val list = NetworkUtils.getLocalIpv4Candidates()
        val primary = list.firstOrNull() ?: ""
        _state.value = _state.value.copy(
            ipCandidates = list,
            localIp = primary,
            joinCode = if (primary.isNotEmpty()) NetworkUtils.ipToJoinCode(primary) else "------"
        )
        return list
    }

    fun selectLevelAsHost(levelId: Int) {
        if (_state.value.role != LanRole.HOST) return
        _state.value = _state.value.copy(selectedLevelId = levelId)
        sendMessage(JSONObject().put("t", "ROOM_INFO").put("levelId", levelId).put("hostName", _state.value.hostName))
    }

    fun startHost(hostName: String, initialLevelId: Int) {
        stopAll()
        intentionalClose = false
        val candidates = refreshLocalIps()
        val primaryIp = candidates.firstOrNull() ?: ""
        val code = if (primaryIp.isNotEmpty()) NetworkUtils.ipToJoinCode(primaryIp) else "------"

        _state.value = LanUiState(
            role = LanRole.HOST,
            phase = LanPhase.HOST_WAITING,
            localIp = primaryIp,
            ipCandidates = candidates,
            joinCode = code,
            hostName = hostName.ifBlank { "المضيف" },
            guestName = "في انتظار الضيف...",
            hostReady = true,
            guestReady = false,
            selectedLevelId = initialLevelId,
            statusMessage = if (primaryIp.isEmpty())
                "لم يتم اكتشاف شبكة! شغّل نقطة الاتصال أو اتصل بـ Wi-Fi ثم اضغط تحديث."
            else
                "بانتظار انضمام اللاعب الثاني على نفس الشبكة أو نقطة الاتصال..."
        )

        acceptJob = scope.launch {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(NetworkUtils.TCP_PORT))
                serverSocket = ss
                while (isActive && !intentionalClose) {
                    val sock = ss.accept()
                    handleNewClientSocket(sock)
                }
            } catch (e: Exception) {
                if (!intentionalClose) {
                    _state.value = _state.value.copy(
                        statusMessage = "تعذّر فتح منفذ الغرفة (${NetworkUtils.TCP_PORT}): ${e.message ?: "خطأ"}"
                    )
                }
            }
        }

        // Answer UDP discovery broadcasts from guest phones
        udpJob = scope.launch {
            try {
                val ds = DatagramSocket(NetworkUtils.UDP_DISCOVERY_PORT)
                ds.broadcast = true
                udpSocket = ds
                val buf = ByteArray(512)
                while (isActive && !intentionalClose) {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    if (msg.startsWith("CBT_DISCOVER")) {
                        val ipNow = NetworkUtils.getPrimaryLocalIp().ifEmpty { _state.value.localIp }
                        val reply = JSONObject()
                            .put("t", "CBT_HERE")
                            .put("ip", ipNow)
                            .put("port", NetworkUtils.TCP_PORT)
                            .put("hostName", _state.value.hostName)
                            .put("levelId", _state.value.selectedLevelId)
                            .put("code", NetworkUtils.ipToJoinCode(ipNow))
                            .toString()
                            .toByteArray(Charsets.UTF_8)
                        val resp = DatagramPacket(reply, reply.size, pkt.address, pkt.port)
                        ds.send(resp)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun handleNewClientSocket(sock: Socket) {
        try {
            clientSocket?.close()
        } catch (_: Exception) {
        }
        clientSocket = sock
        sock.tcpNoDelay = true
        lastPongMs = System.currentTimeMillis()
        writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))

        val welcome = JSONObject()
            .put("t", "WELCOME")
            .put("hostName", _state.value.hostName)
            .put("levelId", _state.value.selectedLevelId)
            .put("resume", _state.value.phase == LanPhase.RECONNECTING || _state.value.phase == LanPhase.PLAYING)
        sendMessage(welcome)

        val wasReconnecting = _state.value.phase == LanPhase.RECONNECTING
        if (wasReconnecting) {
            reconnectJob?.cancel()
            _state.value = _state.value.copy(
                phase = LanPhase.PLAYING,
                reconnectAttempt = 0,
                statusMessage = "تمت إعادة الاتصال بالضيف!"
            )
            onPauseStateChanged?.invoke(false, "")
            startSnapshotLoop()
        } else {
            _state.value = _state.value.copy(
                phase = LanPhase.HOST_WAITING,
                guestReady = false,
                statusMessage = "انضم اللاعب الثاني! جاهز لبدء العد التنازلي."
            )
        }

        startReadLoop(sock)
        startHeartbeatLoop()
    }

    fun startHostCountdown() {
        val st = _state.value
        if (st.role != LanRole.HOST || clientSocket == null) return
        countdownJob?.cancel()
        countdownJob = scope.launch {
            for (sec in 3 downTo 1) {
                _state.value = _state.value.copy(
                    phase = LanPhase.COUNTDOWN,
                    countdownSec = sec,
                    statusMessage = "تبدأ المعركة خلال $sec..."
                )
                sendMessage(
                    JSONObject()
                        .put("t", "COUNTDOWN")
                        .put("sec", sec)
                        .put("levelId", _state.value.selectedLevelId)
                )
                delay(950L)
            }
            _state.value = _state.value.copy(
                phase = LanPhase.PLAYING,
                countdownSec = 0,
                statusMessage = "انطلاق!"
            )
            sendMessage(
                JSONObject()
                    .put("t", "START")
                    .put("levelId", _state.value.selectedLevelId)
            )
            onStartMatch?.invoke(_state.value.selectedLevelId)
            startSnapshotLoop()
        }
    }

    /**
     * Guest tries UDP broadcast discovery first; falls back to manual IP/code entry.
     */
    fun discoverHostAndJoin(guestName: String) {
        stopAll()
        intentionalClose = false
        _state.value = LanUiState(
            role = LanRole.GUEST,
            phase = LanPhase.GUEST_SEARCHING,
            guestName = guestName.ifBlank { "الضيف" },
            statusMessage = "جاري البحث عن غرفة على الشبكة المحلية أو نقطة الاتصال..."
        )
        scope.launch {
            var foundIp: String? = null
            try {
                val ds = DatagramSocket()
                ds.broadcast = true
                ds.soTimeout = 1400
                val payload = "CBT_DISCOVER".toByteArray(Charsets.UTF_8)
                val targets = listOf("255.255.255.255", "192.168.43.255", "192.168.1.255", "192.168.0.255")
                repeat(3) {
                    if (foundIp != null || intentionalClose) return@repeat
                    for (t in targets) {
                        try {
                            ds.send(DatagramPacket(payload, payload.size, InetAddress.getByName(t), NetworkUtils.UDP_DISCOVERY_PORT))
                        } catch (_: Exception) {
                        }
                    }
                    try {
                        val buf = ByteArray(512)
                        val resp = DatagramPacket(buf, buf.size)
                        ds.receive(resp)
                        val obj = JSONObject(String(resp.data, 0, resp.length, Charsets.UTF_8))
                        if (obj.optString("t") == "CBT_HERE") {
                            foundIp = obj.optString("ip").ifBlank { resp.address.hostAddress }
                        }
                    } catch (_: Exception) {
                    }
                }
                ds.close()
            } catch (_: Exception) {
            }

            if (foundIp != null) {
                connectAsGuest(foundIp!!, _state.value.guestName)
            } else if (!intentionalClose) {
                _state.value = _state.value.copy(
                    phase = LanPhase.GUEST_WAITING,
                    statusMessage = "لم يُعثر على غرفة تلقائيًا. أدخل عنوان IP أو رمز الغرفة الظاهر عند المضيف."
                )
            }
        }
    }

    fun joinByIpOrCode(rawInput: String, guestName: String) {
        val ip = NetworkUtils.resolveIpOrCode(rawInput)
        if (ip == null) {
            _state.value = _state.value.copy(
                statusMessage = "صيغة غير صحيحة. أدخل عنوان IP مثل 192.168.x.x أو رمز الغرفة المكوّن من 7 حروف."
            )
            return
        }
        connectAsGuest(ip, guestName)
    }

    private fun connectAsGuest(hostIp: String, guestName: String) {
        intentionalClose = false
        _state.value = _state.value.copy(
            role = LanRole.GUEST,
            phase = LanPhase.GUEST_SEARCHING,
            connectedHostIp = hostIp,
            guestName = guestName.ifBlank { "الضيف" },
            statusMessage = "جاري الاتصال بالمضيف $hostIp:${NetworkUtils.TCP_PORT}..."
        )
        scope.launch {
            try {
                val sock = Socket()
                sock.connect(InetSocketAddress(hostIp, NetworkUtils.TCP_PORT), 4500)
                sock.tcpNoDelay = true
                clientSocket = sock
                lastPongMs = System.currentTimeMillis()
                writer = BufferedWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8))
                sendMessage(
                    JSONObject()
                        .put("t", "HELLO")
                        .put("name", _state.value.guestName)
                )
                _state.value = _state.value.copy(
                    phase = LanPhase.GUEST_WAITING,
                    reconnectAttempt = 0,
                    statusMessage = "تم الاتصال بالمضيف! في انتظار بدء العد التنازلي..."
                )
                startReadLoop(sock)
                startHeartbeatLoop()
            } catch (_: Exception) {
                if (!intentionalClose) {
                    if (_state.value.phase == LanPhase.RECONNECTING) {
                        scheduleReconnect()
                    } else {
                        _state.value = _state.value.copy(
                            phase = LanPhase.GUEST_WAITING,
                            statusMessage = "تعذّر الاتصال بـ $hostIp. تأكد من الاتصال بنفس الشبكة/نقطة الاتصال."
                        )
                    }
                }
            }
        }
    }

    fun sendGuestReady(ready: Boolean) {
        _state.value = _state.value.copy(guestReady = ready)
        sendMessage(JSONObject().put("t", "READY").put("ready", ready))
    }

    fun sendAction(type: String, fromId: Int = -1, toId: Int = -1, pct: Float = 0.5f, nodeId: Int = -1) {
        val obj = JSONObject()
            .put("t", "ACTION")
            .put("act", type)
            .put("from", fromId)
            .put("to", toId)
            .put("pct", pct.toDouble())
            .put("node", nodeId)
        sendMessage(obj)
    }

    private fun startSnapshotLoop() {
        snapshotJob?.cancel()
        if (_state.value.role != LanRole.HOST) return
        // Exactly 15 state snapshots per second (~66 ms interval)
        snapshotJob = scope.launch {
            while (isActive && !intentionalClose && _state.value.phase == LanPhase.PLAYING) {
                val snap = provideSnapshotJson?.invoke()
                if (snap != null) {
                    sendMessage(JSONObject().put("t", "SNAPSHOT").put("s", snap))
                }
                delay(66L)
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && !intentionalClose) {
                delay(1500L)
                sendMessage(JSONObject().put("t", "PING"))
                if (System.currentTimeMillis() - lastPongMs > 4800L) {
                    handleConnectionLost()
                    break
                }
            }
        }
    }

    private fun startReadLoop(sock: Socket) {
        readJob?.cancel()
        readJob = scope.launch {
            try {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                while (isActive && !intentionalClose) {
                    val line = reader.readLine() ?: break
                    lastPongMs = System.currentTimeMillis()
                    handleIncomingJson(JSONObject(line))
                }
            } catch (_: Exception) {
            } finally {
                if (!intentionalClose) handleConnectionLost()
            }
        }
    }

    private fun handleIncomingJson(msg: JSONObject) {
        when (msg.optString("t")) {
            "PING" -> sendMessage(JSONObject().put("t", "PONG"))
            "PONG" -> lastPongMs = System.currentTimeMillis()
            "HELLO" -> {
                _state.value = _state.value.copy(guestName = msg.optString("name", "الضيف"))
            }
            "WELCOME" -> {
                val resume = msg.optBoolean("resume", false)
                _state.value = _state.value.copy(
                    hostName = msg.optString("hostName", "المضيف"),
                    selectedLevelId = msg.optInt("levelId", 1),
                    phase = if (resume) LanPhase.PLAYING else LanPhase.GUEST_WAITING,
                    reconnectAttempt = 0,
                    statusMessage = if (resume) "تمت إعادة الاتصال!" else "متصل بالمضيف! بانتظار البدء..."
                )
                if (resume) onPauseStateChanged?.invoke(false, "")
            }
            "ROOM_INFO" -> {
                _state.value = _state.value.copy(
                    selectedLevelId = msg.optInt("levelId", _state.value.selectedLevelId),
                    hostName = msg.optString("hostName", _state.value.hostName)
                )
            }
            "READY" -> {
                _state.value = _state.value.copy(guestReady = msg.optBoolean("ready", false))
            }
            "COUNTDOWN" -> {
                val sec = msg.optInt("sec", 3)
                _state.value = _state.value.copy(
                    phase = LanPhase.COUNTDOWN,
                    countdownSec = sec,
                    selectedLevelId = msg.optInt("levelId", _state.value.selectedLevelId),
                    statusMessage = "تبدأ المعركة خلال $sec..."
                )
            }
            "START" -> {
                val lvl = msg.optInt("levelId", _state.value.selectedLevelId)
                _state.value = _state.value.copy(
                    phase = LanPhase.PLAYING,
                    selectedLevelId = lvl,
                    countdownSec = 0,
                    statusMessage = "انطلاق!"
                )
                onStartMatch?.invoke(lvl)
            }
            "SNAPSHOT" -> {
                msg.optJSONObject("s")?.let { onRemoteSnapshot?.invoke(it) }
            }
            "ACTION" -> {
                onRemoteAction?.invoke(msg.optString("act"), msg)
            }
            "LEAVE" -> {
                intentionalClose = true
                onPauseStateChanged?.invoke(true, "غادر اللاعب الآخر الغرفة.")
                _state.value = _state.value.copy(
                    phase = LanPhase.DISCONNECTED,
                    statusMessage = "غادر اللاعب الآخر الغرفة."
                )
            }
        }
    }

    private fun handleConnectionLost() {
        val st = _state.value
        if (intentionalClose || st.phase == LanPhase.IDLE || st.phase == LanPhase.DISCONNECTED) return
        snapshotJob?.cancel()
        heartbeatJob?.cancel()

        if (st.phase == LanPhase.PLAYING || st.phase == LanPhase.RECONNECTING) {
            onPauseStateChanged?.invoke(true, "انقطع الاتصال — جاري محاولة إعادة الاتصال...")
            _state.value = st.copy(
                phase = LanPhase.RECONNECTING,
                statusMessage = "انقطع الاتصال — جاري محاولة إعادة الاتصال..."
            )
            if (st.role == LanRole.GUEST) {
                scheduleReconnect()
            } else {
                // Host waits up to 15s for guest to reconnect
                reconnectJob?.cancel()
                reconnectJob = scope.launch {
                    for (attempt in 1..st.maxReconnectAttempts) {
                        if (_state.value.phase != LanPhase.RECONNECTING || intentionalClose) return@launch
                        _state.value = _state.value.copy(
                            reconnectAttempt = attempt,
                            statusMessage = "انقطع اتصال الضيف — محاولة الانتظار ($attempt/${st.maxReconnectAttempts})..."
                        )
                        delay(3000L)
                    }
                    if (_state.value.phase == LanPhase.RECONNECTING) {
                        _state.value = _state.value.copy(
                            phase = LanPhase.DISCONNECTED,
                            statusMessage = "فشلت إعادة الاتصال بالضيف. انتهت الغرفة."
                        )
                    }
                }
            }
        } else {
            _state.value = st.copy(
                phase = if (st.role == LanRole.HOST) LanPhase.HOST_WAITING else LanPhase.GUEST_WAITING,
                statusMessage = "انقطع الاتصال. يمكنك إعادة المحاولة أو الخروج."
            )
        }
    }

    private fun scheduleReconnect() {
        val st = _state.value
        val nextAttempt = st.reconnectAttempt + 1
        if (nextAttempt > st.maxReconnectAttempts) {
            _state.value = st.copy(
                phase = LanPhase.DISCONNECTED,
                statusMessage = "تعذّرت إعادة الاتصال بالمضيف. انتهت الغرفة."
            )
            return
        }
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            _state.value = _state.value.copy(
                phase = LanPhase.RECONNECTING,
                reconnectAttempt = nextAttempt,
                statusMessage = "انقطع الاتصال — محاولة إعادة الاتصال ($nextAttempt/${st.maxReconnectAttempts})..."
            )
            delay(2500L)
            if (!intentionalClose && _state.value.connectedHostIp.isNotEmpty()) {
                connectAsGuest(_state.value.connectedHostIp, _state.value.guestName)
            }
        }
    }

    private fun sendMessage(obj: JSONObject) {
        val w = writer ?: return
        scope.launch {
            try {
                synchronized(w) {
                    w.write(obj.toString())
                    w.newLine()
                    w.flush()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun leaveAndClose() {
        intentionalClose = true
        try {
            writer?.let { w ->
                synchronized(w) {
                    w.write(JSONObject().put("t", "LEAVE").toString())
                    w.newLine()
                    w.flush()
                }
            }
        } catch (_: Exception) {
        }
        stopAll()
        _state.value = LanUiState()
    }

    fun stopAll() {
        intentionalClose = true
        countdownJob?.cancel()
        snapshotJob?.cancel()
        heartbeatJob?.cancel()
        readJob?.cancel()
        acceptJob?.cancel()
        udpJob?.cancel()
        reconnectJob?.cancel()
        try { writer?.close() } catch (_: Exception) {}
        try { clientSocket?.close() } catch (_: Exception) {}
        try { serverSocket?.close() } catch (_: Exception) {}
        try { udpSocket?.close() } catch (_: Exception) {}
        writer = null
        clientSocket = null
        serverSocket = null
        udpSocket = null
    }
}
