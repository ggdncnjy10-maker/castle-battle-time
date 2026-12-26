package com.castlebattle.game

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class CoreLogicTest {

    @Test
    fun shortCodeRoundTripForAnyLanSubnet() {
        val sampleIps = listOf(
            "192.168.43.1",
            "192.168.137.1",
            "192.168.1.24",
            "192.168.225.1",
            "10.0.0.1",
            "10.123.45.67",
            "172.20.10.1",
            "172.16.0.254"
        )
        for (ip in sampleIps) {
            val code = NetworkUtils.encodeIpToShortCode(ip)
            assertTrue("Expected compact code for $ip, got $code", code.length in 7..9)
            assertEquals(ip, NetworkUtils.decodeShortCodeToIp(code))
            assertEquals(ip, NetworkUtils.decodeShortCodeToIp(code.lowercase().replace("-", "")))
        }
        // Corrupted checksum should fail
        val valid = NetworkUtils.encodeIpToShortCode("192.168.43.1")
        val corrupted = valid.dropLast(1) + if (valid.last() == 'A') 'B' else 'A'
        assertNull(NetworkUtils.decodeShortCodeToIp(corrupted))
    }

    @Test
    fun parseJoinInputSupportsAllFormats() {
        val ip = "192.168.43.1"
        val code = NetworkUtils.encodeIpToShortCode(ip)
        val qr = NetworkUtils.buildQrPayload(ip, 47821, "ABCD")

        val fromQr = NetworkUtils.parseJoinInput(qr)
        assertNotNull(fromQr)
        assertEquals(ip, fromQr!!.hostIp)
        assertEquals(47821, fromQr.port)
        assertEquals("ABCD", fromQr.roomId)

        val fromIpPort = NetworkUtils.parseJoinInput("10.0.0.8:50000")
        assertNotNull(fromIpPort)
        assertEquals("10.0.0.8", fromIpPort!!.hostIp)
        assertEquals(50000, fromIpPort.port)

        val fromRawIp = NetworkUtils.parseJoinInput("192.168.1.15")
        assertNotNull(fromRawIp)
        assertEquals("192.168.1.15", fromRawIp!!.hostIp)
        assertEquals(NetworkConstants.PORT, fromRawIp.port)

        val fromCode = NetworkUtils.parseJoinInput(code)
        assertNotNull(fromCode)
        assertEquals(ip, fromCode!!.hostIp)

        assertNull(NetworkUtils.parseJoinInput("not-an-ip"))
    }

    @Test
    fun snapshotProtocolRoundTrip() {
        val engine = GameEngine(Random(7))
        engine.startCountdown(0f)
        engine.step(0.016f)
        assertTrue(engine.requestSpawn(Team.LEFT, UnitType.ARCHER))
        // Accumulate gold for Giant (cost 175, starting gold 120)
        repeat(80) { engine.step(0.05f) }
        assertTrue(engine.requestSpawn(Team.RIGHT, UnitType.GIANT))
        repeat(40) { engine.step(0.05f) }

        val original = engine.buildSnapshot()
        val encoded = NetworkProtocol.encodeSnapshot(original)
        val decoded = NetworkProtocol.decodeSnapshot(JSONObject(encoded))

        assertEquals(original.phase, decoded.phase)
        assertEquals(original.leftHp, decoded.leftHp)
        assertEquals(original.rightHp, decoded.rightHp)
        assertEquals(original.units.size, decoded.units.size)
        assertEquals(original.frenzy, decoded.frenzy)
        assertEquals(original.recentEvents.size, decoded.recentEvents.size)
    }

    @Test
    fun engineEconomyCombatAndCastleVictory() {
        val engine = GameEngine(Random(123))
        engine.startCountdown(1.0f)
        assertEquals(GamePhase.COUNTDOWN, engine.phase)
        assertFalse(engine.requestSpawn(Team.LEFT, UnitType.SWORDSMAN))

        repeat(25) { engine.step(0.05f) }
        assertEquals(GamePhase.PLAYING, engine.phase)

        val goldBefore = engine.leftGold
        assertTrue(engine.requestSpawn(Team.LEFT, UnitType.SWORDSMAN))
        assertEquals(goldBefore - UnitType.SWORDSMAN.cost, engine.leftGold, 0.5f)

        // Advance simulation allowing left army to keep spawning and destroy right castle
        var steps = 0
        while (engine.phase == GamePhase.PLAYING && steps < 4000) {
            engine.requestSpawn(Team.LEFT, UnitType.KNIGHT)
            engine.requestSpawn(Team.LEFT, UnitType.SWORDSMAN)
            engine.step(0.05f)
            steps++
        }

        assertEquals(GamePhase.GAME_OVER, engine.phase)
        assertEquals(Team.LEFT, engine.winner)
        assertEquals(0, engine.rightHp)
        assertEquals(WinReason.DESTROYED, engine.winReason)
    }

    @Test
    fun engineTimeUpSelectsHigherHealthCastle() {
        val engine = GameEngine(Random(9))
        engine.startCountdown(0f)
        engine.step(0.016f)
        assertTrue(engine.requestSpawn(Team.LEFT, UnitType.SWORDSMAN))
        // Run just past 3 minutes
        repeat(3610) {
            engine.step(0.05f)
            if (engine.phase == GamePhase.GAME_OVER) return@repeat
        }
        assertEquals(GamePhase.GAME_OVER, engine.phase)
        assertEquals(Team.LEFT, engine.winner)
    }

    @Test
    fun tcpHostGuestHandshakeSpawnAndSnapshot() {
        val port = 49123
        val connectedLatch = CountDownLatch(1)
        val spawnLatch = CountDownLatch(1)
        val snapLatch = CountDownLatch(1)
        val engine = GameEngine(Random(1))

        val host = HostServer(
            port = port,
            roomId = "TEST",
            onGuestConnected = {
                engine.startCountdown(0f)
                engine.step(0.016f)
                connectedLatch.countDown()
            },
            onGuestSpawn = { unit ->
                if (unit == UnitType.ARCHER) {
                    engine.requestSpawn(Team.RIGHT, unit)
                    spawnLatch.countDown()
                }
            },
            onGuestRematch = {},
            onGuestLeft = {},
            onGuestDisconnected = {},
            onError = {}
        )
        host.start()

        val client = GuestClient(
            hostIp = "127.0.0.1",
            port = port,
            clientId = "guest-test-1",
            roomId = "TEST",
            onConnected = {},
            onSnapshot = { snap ->
                if (snap.units.any { it.team == Team.RIGHT && it.type == UnitType.ARCHER }) {
                    snapLatch.countDown()
                }
            },
            onReconnecting = {},
            onHostLeft = {},
            onConnectFailed = {}
        )

        try {
            Thread.sleep(150)
            client.connect()
            assertTrue("Guest should connect to host", connectedLatch.await(3, TimeUnit.SECONDS))
            client.sendSpawn(UnitType.ARCHER)
            assertTrue("Host should receive guest SPAWN action", spawnLatch.await(3, TimeUnit.SECONDS))
            host.sendSnapshot(engine.buildSnapshot())
            assertTrue("Guest should receive snapshot with spawned unit", snapLatch.await(3, TimeUnit.SECONDS))
        } finally {
            client.stop()
            host.stop()
        }
    }
}
