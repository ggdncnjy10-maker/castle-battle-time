package com.castlebattle.game

import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Authoritative Host TCP server.
 * Accepts a single Guest player on fixed port, sends snapshots at 15 Hz,
 * and allows seamless reconnect if the same clientId returns after a drop.
 */
class HostServer(
    private val port: Int = NetworkConstants.PORT,
    private val roomId: String,
    private val onGuestConnected: (resumed: Boolean) -> Unit,
    private val onGuestSpawn: (UnitType) -> Unit,
    private val onGuestRematch: () -> Unit,
    private val onGuestLeft: () -> Unit,
    private val onGuestDisconnected: () -> Unit,
    private val onError: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val sendExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var udpDiscoverySocket: java.net.DatagramSocket? = null

    @Volatile
    private var activeSocket: Socket? = null

    @Volatile
    private var activeWriter: BufferedWriter? = null

    @Volatile
    private var activeClientId: String? = null

    @Volatile
    private var lastHeardMs: Long = 0L

    @Volatile
    var isGuestConnected: Boolean = false
        private set

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("0.0.0.0", port))
                serverSocket = ss

                while (running.get()) {
                    val client = try {
                        ss.accept()
                    } catch (e: Exception) {
                        if (running.get()) {
                            onError("تعذر استقبال الاتصال: ${e.message ?: "خطأ في الشبكة"}")
                        }
                        break
                    }
                    handleClientConnection(client)
                }
            } catch (e: Exception) {
                if (running.get()) {
                    onError("تعذر فتح الغرفة على المنفذ $port: ${e.message ?: "تأكد أن الغرفة غير مفتوحة"}")
                }
            } finally {
                running.set(false)
            }
        }, "CastleHostAccept").start()

        startUdpDiscoveryResponder()
    }

    private fun startUdpDiscoveryResponder() {
        Thread({
            try {
                val ds = java.net.DatagramSocket(null)
                ds.reuseAddress = true
                ds.broadcast = true
                ds.bind(InetSocketAddress("0.0.0.0", NetworkConstants.DISCOVERY_PORT))
                udpDiscoverySocket = ds
                val buf = ByteArray(256)
                while (running.get()) {
                    val pkt = java.net.DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8).trim()
                    if (msg.startsWith(NetworkConstants.DISCOVERY_QUERY)) {
                        val ip = NetworkUtils.detectLanIpv4Addresses().firstOrNull().orEmpty()
                        val replyText = "${NetworkConstants.DISCOVERY_REPLY}|$ip|$port|$roomId"
                        val replyBytes = replyText.toByteArray(StandardCharsets.UTF_8)
                        val resp = java.net.DatagramPacket(replyBytes, replyBytes.size, pkt.address, pkt.port)
                        try {
                            ds.send(resp)
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }, "CastleHostDiscovery").start()
    }

    private fun handleClientConnection(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = NetworkConstants.PEER_TIMEOUT_MS.toInt()
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))

            val firstLine = reader.readLine()
            if (firstLine == null) {
                socket.close()
                return
            }
            val hello = JSONObject(firstLine)
            if (hello.optString("t") != "HELLO") {
                socket.close()
                return
            }

            val incomingClientId = hello.optString("cid", "")
            val previousClientId = activeClientId
            val isResume = previousClientId != null && previousClientId == incomingClientId

            // If another player is already actively connected, reject gracefully
            if (isGuestConnected && !isResume &&
                (System.currentTimeMillis() - lastHeardMs) < NetworkConstants.PEER_TIMEOUT_MS
            ) {
                try {
                    writer.write(NetworkProtocol.encodeBye("ROOM_FULL"))
                    writer.newLine()
                    writer.flush()
                } catch (_: Exception) {
                }
                socket.close()
                return
            }

            // Close stale socket if reconnecting
            closeActiveSocketQuietly()

            activeSocket = socket
            activeWriter = writer
            activeClientId = incomingClientId.ifBlank { "guest" }
            lastHeardMs = System.currentTimeMillis()
            isGuestConnected = true

            sendLineRaw(writer, NetworkProtocol.encodeWelcome(Team.RIGHT, roomId, isResume))
            onGuestConnected(isResume)

            var gracefulLeave = false
            while (running.get() && activeSocket === socket && !socket.isClosed) {
                val line = reader.readLine() ?: break
                lastHeardMs = System.currentTimeMillis()
                val obj = try {
                    JSONObject(line)
                } catch (_: Exception) {
                    continue
                }
                when (obj.optString("t")) {
                    "SPAWN" -> {
                        val unitType = UnitType.fromId(obj.optInt("u", 0))
                        onGuestSpawn(unitType)
                    }
                    "PING" -> {
                        val ts = obj.optLong("ts", 0L)
                        sendLineAsync(NetworkProtocol.encodePong(ts))
                    }
                    "REMATCH" -> onGuestRematch()
                    "LEAVE" -> {
                        gracefulLeave = true
                        break
                    }
                }
            }

            if (activeSocket === socket) {
                closeActiveSocketQuietly()
                isGuestConnected = false
                if (running.get()) {
                    if (gracefulLeave) onGuestLeft() else onGuestDisconnected()
                }
            }
        } catch (_: Exception) {
            if (activeSocket === socket) {
                closeActiveSocketQuietly()
                isGuestConnected = false
                if (running.get()) onGuestDisconnected()
            }
        }
    }

    fun checkTimeout(): Boolean {
        if (!isGuestConnected) return false
        val elapsed = System.currentTimeMillis() - lastHeardMs
        if (elapsed > NetworkConstants.PEER_TIMEOUT_MS) {
            closeActiveSocketQuietly()
            isGuestConnected = false
            onGuestDisconnected()
            return true
        }
        return false
    }

    fun sendSnapshot(snapshot: GameSnapshot) {
        if (!isGuestConnected) return
        val json = NetworkProtocol.encodeSnapshot(snapshot)
        sendLineAsync(json)
    }

    fun sendByeAndStop(reason: String = "HOST_LEFT") {
        val writer = activeWriter
        if (writer != null) {
            try {
                writer.write(NetworkProtocol.encodeBye(reason))
                writer.newLine()
                writer.flush()
            } catch (_: Exception) {
            }
        }
        stop()
    }

    fun stop() {
        running.set(false)
        closeActiveSocketQuietly()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        try {
            udpDiscoverySocket?.close()
        } catch (_: Exception) {
        }
        udpDiscoverySocket = null
        sendExecutor.shutdownNow()
    }

    private fun sendLineAsync(line: String) {
        if (!running.get() || sendExecutor.isShutdown) return
        val writer = activeWriter ?: return
        try {
            sendExecutor.execute {
                try {
                    if (activeWriter === writer) {
                        sendLineRaw(writer, line)
                    }
                } catch (_: Exception) {
                    if (activeWriter === writer) {
                        closeActiveSocketQuietly()
                        isGuestConnected = false
                        if (running.get()) onGuestDisconnected()
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun sendLineRaw(writer: BufferedWriter, line: String) {
        synchronized(writer) {
            writer.write(line)
            writer.newLine()
            writer.flush()
        }
    }

    private fun closeActiveSocketQuietly() {
        val s = activeSocket
        activeSocket = null
        activeWriter = null
        try {
            s?.close()
        } catch (_: Exception) {
        }
    }
}

/**
 * Guest TCP client.
 * Never runs game simulation locally — only sends player actions and renders Host snapshots.
 * Automatically retries connecting if the network drops temporarily.
 */
class GuestClient(
    private val hostIp: String,
    private val port: Int,
    private val clientId: String,
    private val roomId: String = "",
    private val onConnected: (resumed: Boolean) -> Unit,
    private val onSnapshot: (GameSnapshot) -> Unit,
    private val onReconnecting: (attempt: Int) -> Unit,
    private val onHostLeft: (reason: String) -> Unit,
    private val onConnectFailed: (String) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val sendExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var writer: BufferedWriter? = null

    @Volatile
    private var hasEverConnected = false

    @Volatile
    private var retryNowSignal = false

    fun connect() {
        if (!running.compareAndSet(false, true)) return
        Thread({
            var attempts = 0
            while (running.get()) {
                attempts++
                if (hasEverConnected) {
                    onReconnecting(attempts)
                }
                val connected = trySingleSession()
                if (!running.get()) break
                if (!hasEverConnected) {
                    if (!connected) {
                        onConnectFailed("تعذر الاتصال بـ $hostIp:$port.\nتأكد أن الجوالين على نفس الشبكة أو نقطة الاتصال.")
                    }
                    break
                }
                // Wait before reconnect attempt (unless user tapped "retry now")
                val deadline = System.currentTimeMillis() + NetworkConstants.RECONNECT_INTERVAL_MS
                while (running.get() && !retryNowSignal && System.currentTimeMillis() < deadline) {
                    Thread.sleep(80L)
                }
                retryNowSignal = false
            }
            running.set(false)
        }, "CastleGuestLoop").start()
    }

    fun triggerRetryNow() {
        retryNowSignal = true
    }

    private fun trySingleSession(): Boolean {
        var s: Socket? = null
        try {
            s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(hostIp, port), 3000)
            s.soTimeout = (NetworkConstants.PEER_TIMEOUT_MS + 1000L).toInt()
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8))
            val out = BufferedWriter(OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8))

            socket = s
            writer = out

            sendLineRaw(out, NetworkProtocol.encodeHello(clientId, roomId))

            var welcomed = false
            var pingThread: Thread? = null
            try {
                while (running.get() && !s.isClosed) {
                    val line = reader.readLine() ?: break
                    val obj = try {
                        JSONObject(line)
                    } catch (_: Exception) {
                        continue
                    }
                    when (obj.optString("t")) {
                        "WELCOME" -> {
                            welcomed = true
                            hasEverConnected = true
                            val resumed = obj.optBoolean("res", false)
                            onConnected(resumed)
                            pingThread = startPingLoop(out)
                        }
                        "STATE" -> {
                            val snap = NetworkProtocol.decodeSnapshot(obj)
                            onSnapshot(snap)
                        }
                        "BYE" -> {
                            val reason = obj.optString("r", "HOST_LEFT")
                            running.set(false)
                            onHostLeft(reason)
                            return true
                        }
                    }
                }
            } finally {
                pingThread?.interrupt()
            }
            return welcomed
        } catch (_: Exception) {
            return false
        } finally {
            if (socket === s) {
                socket = null
                writer = null
            }
            try {
                s?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun startPingLoop(out: BufferedWriter): Thread {
        val t = Thread({
            while (running.get() && writer === out) {
                try {
                    Thread.sleep(NetworkConstants.PING_INTERVAL_MS)
                    if (writer === out) {
                        sendLineRaw(out, NetworkProtocol.encodePing(System.currentTimeMillis()))
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Exception) {
                    break
                }
            }
        }, "CastleGuestPing")
        t.start()
        return t
    }

    fun sendSpawn(unit: UnitType) = sendLineAsync(NetworkProtocol.encodeSpawn(unit))
    fun sendRematch() = sendLineAsync(NetworkProtocol.encodeRematch())

    fun leaveAndStop() {
        val out = writer
        if (out != null) {
            try {
                sendLineRaw(out, NetworkProtocol.encodeLeave())
            } catch (_: Exception) {
            }
        }
        stop()
    }

    fun stop() {
        running.set(false)
        retryNowSignal = true
        val s = socket
        socket = null
        writer = null
        try {
            s?.close()
        } catch (_: Exception) {
        }
        sendExecutor.shutdownNow()
    }

    private fun sendLineAsync(line: String) {
        if (!running.get() || sendExecutor.isShutdown) return
        val out = writer ?: return
        try {
            sendExecutor.execute {
                try {
                    if (writer === out) sendLineRaw(out, line)
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun sendLineRaw(out: BufferedWriter, line: String) {
        synchronized(out) {
            out.write(line)
            out.newLine()
            out.flush()
        }
    }
}
