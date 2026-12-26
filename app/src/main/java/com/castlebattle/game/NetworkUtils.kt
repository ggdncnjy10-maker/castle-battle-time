package com.castlebattle.game

import java.net.Inet4Address
import java.net.NetworkInterface
import kotlin.random.Random

data class JoinEndpoint(
    val hostIp: String,
    val port: Int = NetworkConstants.PORT,
    val roomId: String = ""
)

object NetworkUtils {
    private const val BASE36 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    /**
     * Detects real private IPv4 LAN addresses on this device without assuming a fixed hotspot IP.
     * Hotspot/AP interfaces are ranked first, followed by Wi-Fi and other private LAN interfaces.
     */
    fun detectLanIpv4Addresses(): List<String> {
        val candidates = mutableListOf<Pair<Int, String>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (iface in interfaces) {
                val name = (iface.name ?: "").lowercase()
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                if (isExcludedInterface(name)) continue

                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (isPrivateLanIp(ip)) {
                            val priority = interfacePriority(name, ip)
                            candidates.add(priority to ip)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }

        return candidates
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
    }

    private fun isExcludedInterface(name: String): Boolean {
        val excludedPrefixes = listOf(
            "lo", "tun", "tap", "ppp", "dummy", "rmnet", "ccmni", "pdp", "ipsec", "v4-rmnet", "sit", "clat"
        )
        return excludedPrefixes.any { name.startsWith(it) }
    }

    private fun interfacePriority(name: String, ip: String): Int {
        // Lower score = higher priority
        return when {
            name.contains("ap") || name.contains("softap") || name.contains("swlan") ||
                name.contains("tether") || name.contains("rndis") || name.startsWith("wlan1") ||
                name.startsWith("wlan2") -> 1
            name.contains("p2p") -> 2
            name.startsWith("wlan") || name.contains("wifi") -> 3
            name.startsWith("eth") -> 4
            ip.endsWith(".1") && ip.startsWith("192.168.") -> 2
            else -> 5
        }
    }

    fun isPrivateLanIp(ip: String): Boolean {
        val parts = parseIpv4Bytes(ip) ?: return false
        val a = parts[0]
        val b = parts[1]
        return (a == 10) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }

    fun parseIpv4Bytes(ip: String): IntArray? {
        val trimmed = ip.trim()
        val segments = trimmed.split(".")
        if (segments.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val v = segments[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            out[i] = v
        }
        return out
    }

    /**
     * Encodes any IPv4 address into a compact Base36 join code with 1 checksum character.
     * Example: 192.168.43.1 -> "1HGH-75K" (works for any subnet, no fixed IP assumption).
     */
    fun encodeIpToShortCode(ip: String): String {
        val bytes = parseIpv4Bytes(ip) ?: return ""
        val value = ((bytes[0].toLong() shl 24) or
            (bytes[1].toLong() shl 16) or
            (bytes[2].toLong() shl 8) or
            bytes[3].toLong()) and 0xFFFFFFFFL
        val raw = value.toString(36).uppercase().padStart(6, '0')
        val checkIdx = checksumIndex(raw)
        val full = raw + BASE36[checkIdx]
        return if (full.length > 4) "${full.substring(0, 4)}-${full.substring(4)}" else full
    }

    /**
     * Decodes a Base36 + checksum join code back to its exact IPv4 address.
     */
    fun decodeShortCodeToIp(input: String): String? {
        val clean = input.trim().uppercase().replace("-", "").replace(" ", "")
        if (clean.length < 7 || clean.length > 8) return null
        if (!clean.all { it in BASE36 }) return null

        val body = clean.dropLast(1)
        val checkChar = clean.last()
        if (BASE36[checksumIndex(body)] != checkChar) return null

        val value = body.toLongOrNull(36) ?: return null
        if (value !in 0L..0xFFFFFFFFL) return null
        val b0 = ((value shr 24) and 0xFF).toInt()
        val b1 = ((value shr 16) and 0xFF).toInt()
        val b2 = ((value shr 8) and 0xFF).toInt()
        val b3 = (value and 0xFF).toInt()
        return "$b0.$b1.$b2.$b3"
    }

    private fun checksumIndex(body: String): Int {
        var sum = 0
        for ((idx, ch) in body.withIndex()) {
            val v = BASE36.indexOf(ch)
            if (v < 0) return 0
            sum += v * (idx + 3)
        }
        return sum % 36
    }

    fun generateRoomId(): String {
        return (0 until 4).map { BASE36[Random.nextInt(BASE36.length)] }.joinToString("")
    }

    fun buildQrPayload(ip: String, port: Int = NetworkConstants.PORT, roomId: String): String {
        val code = encodeIpToShortCode(ip)
        return "${NetworkConstants.QR_PREFIX}|$ip|$port|$code|$roomId"
    }

    /**
     * Parses any user input:
     * 1. QR payload: "CBT1|192.168.43.1|47821|1HGH-75K|ABCD"
     * 2. IP:PORT:    "192.168.43.1:47821"
     * 3. Plain IPv4: "192.168.43.1"
     * 4. Short code: "1HGH-75K" or "1HGH75K"
     */
    fun parseJoinInput(rawInput: String): JoinEndpoint? {
        val input = rawInput.trim()
        if (input.isEmpty()) return null

        // 1. QR payload
        if (input.startsWith("${NetworkConstants.QR_PREFIX}|")) {
            val parts = input.split("|")
            if (parts.size >= 3) {
                val ip = parts[1].trim()
                val port = parts[2].trim().toIntOrNull() ?: NetworkConstants.PORT
                val roomId = parts.getOrNull(4)?.trim() ?: ""
                if (parseIpv4Bytes(ip) != null && port in 1..65535) {
                    return JoinEndpoint(ip, port, roomId)
                }
            }
            return null
        }

        // 2. IP:PORT
        if (input.contains(":")) {
            val parts = input.split(":")
            if (parts.size == 2) {
                val ip = parts[0].trim()
                val port = parts[1].trim().toIntOrNull()
                if (parseIpv4Bytes(ip) != null && port != null && port in 1..65535) {
                    return JoinEndpoint(ip, port)
                }
            }
            return null
        }

        // 3. Plain IPv4
        if (parseIpv4Bytes(input) != null) {
            return JoinEndpoint(input, NetworkConstants.PORT)
        }

        // 4. Short code
        val decoded = decodeShortCodeToIp(input) ?: return null
        return JoinEndpoint(decoded, NetworkConstants.PORT)
    }

    /**
     * Broadcasts a UDP discovery query on the local Wi-Fi / Hotspot subnet so a guest can find
     * the host automatically without typing an IP address. Returns null if no host responds.
     */
    fun discoverHostOnLan(timeoutMs: Long = 2200L): JoinEndpoint? {
        var socket: java.net.DatagramSocket? = null
        try {
            socket = java.net.DatagramSocket()
            socket.broadcast = true
            socket.soTimeout = 700
            val queryBytes = NetworkConstants.DISCOVERY_QUERY.toByteArray(Charsets.UTF_8)

            val targets = linkedSetOf("255.255.255.255")
            for (localIp in detectLanIpv4Addresses()) {
                val bytes = parseIpv4Bytes(localIp) ?: continue
                targets.add("${bytes[0]}.${bytes[1]}.${bytes[2]}.255")
                // On mobile hotspots, the host is often the .1 gateway of the guest's subnet
                if (bytes[3] != 1) {
                    targets.add("${bytes[0]}.${bytes[1]}.${bytes[2]}.1")
                }
            }

            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(256)
            while (System.currentTimeMillis() < deadline) {
                for (target in targets) {
                    try {
                        val addr = java.net.InetAddress.getByName(target)
                        socket.send(
                            java.net.DatagramPacket(
                                queryBytes,
                                queryBytes.size,
                                addr,
                                NetworkConstants.DISCOVERY_PORT
                            )
                        )
                    } catch (_: Exception) {
                    }
                }
                try {
                    val reply = java.net.DatagramPacket(buf, buf.size)
                    socket.receive(reply)
                    val text = String(reply.data, 0, reply.length, Charsets.UTF_8).trim()
                    if (text.startsWith("${NetworkConstants.DISCOVERY_REPLY}|")) {
                        val parts = text.split("|")
                        val ip = parts.getOrNull(1)?.trim().orEmpty().ifBlank { reply.address.hostAddress.orEmpty() }
                        val port = parts.getOrNull(2)?.trim()?.toIntOrNull() ?: NetworkConstants.PORT
                        val roomId = parts.getOrNull(3)?.trim().orEmpty()
                        if (parseIpv4Bytes(ip) != null && port in 1..65535) {
                            return JoinEndpoint(ip, port, roomId)
                        }
                    }
                } catch (_: java.net.SocketTimeoutException) {
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
        return null
    }
}
