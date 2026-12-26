package com.castlebattle.game

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Compact newline-delimited JSON protocol for low-latency local TCP multiplayer.
 */
object NetworkProtocol {

    fun encodeHello(clientId: String, roomId: String = ""): String =
        JSONObject()
            .put("t", "HELLO")
            .put("cid", clientId)
            .put("rid", roomId)
            .put("v", NetworkConstants.PROTOCOL_VERSION)
            .toString()

    fun encodeWelcome(team: Team, roomId: String, resumed: Boolean): String =
        JSONObject()
            .put("t", "WELCOME")
            .put("team", team.id)
            .put("rid", roomId)
            .put("res", resumed)
            .toString()

    fun encodeSpawn(unit: UnitType): String =
        JSONObject()
            .put("t", "SPAWN")
            .put("u", unit.id)
            .toString()

    fun encodePing(tsMs: Long): String =
        JSONObject()
            .put("t", "PING")
            .put("ts", tsMs)
            .toString()

    fun encodePong(tsMs: Long): String =
        JSONObject()
            .put("t", "PONG")
            .put("ts", tsMs)
            .toString()

    fun encodeRematch(): String = JSONObject().put("t", "REMATCH").toString()
    fun encodeLeave(): String = JSONObject().put("t", "LEAVE").toString()
    fun encodeBye(reason: String): String =
        JSONObject()
            .put("t", "BYE")
            .put("r", reason)
            .toString()

    fun encodeSnapshot(snap: GameSnapshot): String {
        val unitsArr = JSONArray()
        for (u in snap.units) {
            unitsArr.put(
                JSONArray()
                    .put(u.id)
                    .put(u.team.id)
                    .put(u.type.id)
                    .put(round1(u.x))
                    .put(u.hp)
                    .put(u.maxHp)
                    .put(round2(u.lane))
                    .put(if (u.attacking) 1 else 0)
                    .put(round2(u.attackTimer))
            )
        }

        val projArr = JSONArray()
        for (p in snap.projectiles) {
            projArr.put(
                JSONArray()
                    .put(p.id)
                    .put(p.team.id)
                    .put(round1(p.startX))
                    .put(round1(p.targetX))
                    .put(round2(p.lane))
                    .put(round2(p.progress))
            )
        }

        val evArr = JSONArray()
        for (e in snap.recentEvents) {
            evArr.put(
                JSONArray()
                    .put(e.seq)
                    .put(e.type.id)
                    .put(e.team.id)
                    .put(round1(e.x))
                    .put(round2(e.lane))
                    .put(e.value)
            )
        }

        return JSONObject()
            .put("t", "STATE")
            .put("tk", snap.tick)
            .put("ph", snap.phase.name)
            .put("cd", round2(snap.countdownSec))
            .put("tm", round1(snap.remainingSec))
            .put("lh", snap.leftHp)
            .put("rh", snap.rightHp)
            .put("lg", round1(snap.leftGold))
            .put("rg", round1(snap.rightGold))
            .put("fx", snap.frenzy)
            .put("w", snap.winner?.id ?: -1)
            .put("dr", snap.isDraw)
            .put("wr", snap.winReason.name)
            .put("pr", snap.pauseReason)
            .put("pe", snap.pauseElapsedSec)
            .put("lr", snap.leftRematch)
            .put("rr", snap.rightRematch)
            .put("u", unitsArr)
            .put("p", projArr)
            .put("e", evArr)
            .toString()
    }

    fun decodeSnapshot(obj: JSONObject): GameSnapshot {
        val units = mutableListOf<UnitSnapshot>()
        val uArr = obj.optJSONArray("u")
        if (uArr != null) {
            for (i in 0 until uArr.length()) {
                val a = uArr.optJSONArray(i) ?: continue
                if (a.length() < 9) continue
                units.add(
                    UnitSnapshot(
                        id = a.optInt(0),
                        team = Team.fromId(a.optInt(1)),
                        type = UnitType.fromId(a.optInt(2)),
                        x = a.optDouble(3, 0.0).toFloat(),
                        hp = a.optInt(4),
                        maxHp = a.optInt(5, 100),
                        lane = a.optDouble(6, 0.0).toFloat(),
                        attacking = a.optInt(7) == 1,
                        attackTimer = a.optDouble(8, 0.0).toFloat()
                    )
                )
            }
        }

        val projectiles = mutableListOf<ProjectileSnapshot>()
        val pArr = obj.optJSONArray("p")
        if (pArr != null) {
            for (i in 0 until pArr.length()) {
                val a = pArr.optJSONArray(i) ?: continue
                if (a.length() < 6) continue
                projectiles.add(
                    ProjectileSnapshot(
                        id = a.optInt(0),
                        team = Team.fromId(a.optInt(1)),
                        startX = a.optDouble(2, 0.0).toFloat(),
                        targetX = a.optDouble(3, 0.0).toFloat(),
                        lane = a.optDouble(4, 0.0).toFloat(),
                        progress = a.optDouble(5, 0.0).toFloat()
                    )
                )
            }
        }

        val events = mutableListOf<FxEvent>()
        val eArr = obj.optJSONArray("e")
        if (eArr != null) {
            for (i in 0 until eArr.length()) {
                val a = eArr.optJSONArray(i) ?: continue
                if (a.length() < 6) continue
                events.add(
                    FxEvent(
                        seq = a.optInt(0),
                        type = FxEventType.fromId(a.optInt(1)),
                        team = Team.fromId(a.optInt(2)),
                        x = a.optDouble(3, 0.0).toFloat(),
                        lane = a.optDouble(4, 0.0).toFloat(),
                        value = a.optInt(5)
                    )
                )
            }
        }

        val phaseName = obj.optString("ph", GamePhase.WAITING.name)
        val phase = GamePhase.entries.firstOrNull { it.name == phaseName } ?: GamePhase.WAITING
        val winReasonName = obj.optString("wr", WinReason.NONE.name)
        val winReason = WinReason.entries.firstOrNull { it.name == winReasonName } ?: WinReason.NONE
        val winnerId = obj.optInt("w", -1)

        return GameSnapshot(
            tick = obj.optInt("tk"),
            phase = phase,
            countdownSec = obj.optDouble("cd", 0.0).toFloat(),
            remainingSec = obj.optDouble("tm", GameConstants.MATCH_DURATION_SEC.toDouble()).toFloat(),
            leftHp = obj.optInt("lh", GameConstants.CASTLE_MAX_HP),
            rightHp = obj.optInt("rh", GameConstants.CASTLE_MAX_HP),
            leftGold = obj.optDouble("lg", GameConstants.START_GOLD.toDouble()).toFloat(),
            rightGold = obj.optDouble("rg", GameConstants.START_GOLD.toDouble()).toFloat(),
            frenzy = obj.optBoolean("fx", false),
            winner = if (winnerId == 0 || winnerId == 1) Team.fromId(winnerId) else null,
            isDraw = obj.optBoolean("dr", false),
            winReason = winReason,
            pauseReason = obj.optString("pr", ""),
            pauseElapsedSec = obj.optInt("pe", 0),
            leftRematch = obj.optBoolean("lr", false),
            rightRematch = obj.optBoolean("rr", false),
            units = units,
            projectiles = projectiles,
            recentEvents = events
        )
    }

    private fun round1(v: Float): Double = ((v * 10f).roundToInt() / 10.0)
    private fun round2(v: Float): Double = ((v * 100f).roundToInt() / 100.0)
}
