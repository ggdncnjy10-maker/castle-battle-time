package com.castlebattle.time.net

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {
    const val TCP_PORT = 7777
    const val UDP_DISCOVERY_PORT = 7778
    private const val CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    /**
     * Discovers all active non-loopback IPv4 addresses on the device.
     * Hotspot / Wi-Fi interfaces are prioritized, WITHOUT assuming any fixed IP.
     */
    fun getLocalIpv4Candidates(): List<String> {
        val ranked = mutableListOf<Pair<Int, String>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val name = nif.name.lowercase()
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val score = when {
                            name.startsWith("ap") || name.contains("softap") || name.contains("swlan") -> 100
                            name.startsWith("wlan") || name.startsWith("wifi") -> 85
                            name.startsWith("rndis") || name.startsWith("usb") -> 70
                            ip.startsWith("192.168.") -> 60
                            ip.startsWith("10.") -> 55
                            ip.startsWith("172.") -> 50
                            else -> 20
                        }
                        ranked.add(score to ip)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return ranked
            .sortedByDescending { it.first }
            .map { it.second }
            .distinct()
    }

    fun getPrimaryLocalIp(): String {
        return getLocalIpv4Candidates().firstOrNull() ?: ""
    }

    /**
     * Encodes an IPv4 address (e.g. "192.168.43.12") into a compact 7-char join code (e.g. "ABCD-EFG")
     * using base-32 with visually unambiguous characters.
     */
    fun ipToJoinCode(ip: String): String {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return "------"
        val nums = parts.map { it.toIntOrNull() ?: return "------" }
        if (nums.any { it !in 0..255 }) return "------"
        var value = ((nums[0].toLong() shl 24) or
                (nums[1].toLong() shl 16) or
                (nums[2].toLong() shl 8) or
                nums[3].toLong()) and 0xFFFFFFFFL
        val chars = CharArray(7)
        val base = CODE_ALPHABET.length.toLong() // 32
        for (i in 6 downTo 0) {
            chars[i] = CODE_ALPHABET[(value % base).toInt()]
            value /= base
        }
        val raw = String(chars)
        return "${raw.substring(0, 4)}-${raw.substring(4, 7)}"
    }

    /**
     * Accepts either a raw IPv4 string ("192.168.x.x") OR a short join code ("XXXX-XXX").
     */
    fun resolveIpOrCode(input: String): String? {
        val trimmed = input.trim().uppercase()
        if (isValidIpv4(trimmed)) return trimmed
        val clean = trimmed.replace("-", "").replace(" ", "")
        if (clean.length != 7) return null
        var value = 0L
        val base = CODE_ALPHABET.length.toLong()
        for (ch in clean) {
            val idx = CODE_ALPHABET.indexOf(ch)
            if (idx < 0) return null
            value = value * base + idx
        }
        val a = (value shr 24) and 0xFF
        val b = (value shr 16) and 0xFF
        val c = (value shr 8) and 0xFF
        val d = value and 0xFF
        val ip = "$a.$b.$c.$d"
        return if (isValidIpv4(ip)) ip else null
    }

    fun isValidIpv4(ip: String): Boolean {
        val parts = ip.trim().split(".")
        if (parts.size != 4) return false
        return parts.all { p ->
            val n = p.toIntOrNull()
            n != null && n in 0..255 && p == n.toString()
        }
    }

    /**
     * Generates a crisp offline QR code Bitmap encoding "CBT:<ip>:<port>:<code".
     */
    fun generateQrBitmap(payload: String, sizePx: Int = 512): Bitmap? {
        return try {
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            val dark = Color.rgb(18, 11, 7)       // Royal deep wood
            val light = Color.rgb(251, 242, 220)  // Royal ivory
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) dark else light)
                }
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }
}
