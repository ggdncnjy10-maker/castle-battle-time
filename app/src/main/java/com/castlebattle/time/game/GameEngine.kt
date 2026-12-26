package com.castlebattle.time.game

import androidx.compose.ui.graphics.Color
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class GameEngine {

    private var currentLevel: LevelDef? = null
    private var tickCount: Int = 0
    private var elapsed: Float = 0f
    private var status: String = "playing"
    private var winner: Int = -1
    private var pausedReason: String = ""
    private var isMultiplayer: Boolean = false
    private var nextTroopId: Int = 1

    private val nodes = ArrayList<GameNode>()
    private val edges = ArrayList<EdgeDef>()
    private val edgeLengths = ArrayList<Float>()
    private val troops = ArrayList<TroopGroup>()
    private val lasers = ArrayList<LaserBeam>()
    val fxBursts = ArrayList<FxBurst>()

    private val goldMap = HashMap<Int, Float>()
    private val aiTimers = HashMap<Int, Float>()
    private var aiDifficulty: String = "normal"

    var onCaptureEvent: ((nodeId: Int, newOwner: Int) -> Unit)? = null
    var onLaserEvent: (() -> Unit)? = null
    var onMatchEnd: ((winner: Int) -> Unit)? = null

    fun startMatch(level: LevelDef, multiplayer: Boolean) {
        currentLevel = level
        isMultiplayer = multiplayer
        aiDifficulty = level.diff
        tickCount = 0
        elapsed = 0f
        status = "playing"
        winner = -1
        pausedReason = ""
        nextTroopId = 1

        nodes.clear()
        edges.clear()
        edgeLengths.clear()
        troops.clear()
        lasers.clear()
        fxBursts.clear()
        goldMap.clear()
        aiTimers.clear()

        for (nd in level.nodes) {
            nodes.add(
                GameNode(
                    id = nd.id,
                    x = nd.x,
                    y = nd.y,
                    type = nd.type,
                    owner = nd.presetOwner,
                    troops = nd.troops,
                    lvl = nd.lvl.coerceIn(1, 3)
                )
            )
            if (nd.presetOwner >= 0) {
                goldMap[nd.presetOwner] = level.startGold.toFloat()
            }
        }
        // In 2-player LAN mode, keep only player 0 (Host) and player 1 (Guest) active; convert extra AI slots to neutral
        if (multiplayer) {
            for (n in nodes) {
                if (n.owner > 1) {
                    n.owner = -1
                    n.troops = max(6f, n.troops * 0.55f)
                }
            }
            goldMap.clear()
            goldMap[0] = level.startGold.toFloat()
            goldMap[1] = level.startGold.toFloat()
        }

        edges.addAll(level.edges)
        for (e in edges) {
            edgeLengths.add(computeBezierLength(e))
        }

        val owners = nodes.map { it.owner }.filter { it >= 0 }.toSet()
        for (o in owners) {
            if (!multiplayer && o != 0) {
                aiTimers[o] = 1.4f + Random.nextFloat() * 0.8f
            }
        }
    }

    fun setPaused(paused: Boolean, reason: String = "") {
        if (status.startsWith("win_")) return
        if (paused) {
            status = "paused"
            pausedReason = reason
        } else {
            status = "playing"
            pausedReason = ""
        }
    }

    fun sendTroops(player: Int, fromId: Int, toId: Int, pct: Float): Boolean {
        if (status != "playing" || fromId == toId) return false
        val from = nodes.firstOrNull { it.id == fromId } ?: return false
        val to = nodes.firstOrNull { it.id == toId } ?: return false
        if (from.owner != player) return false

        val edgeIdx = findEdgeIndex(fromId, toId)
        if (edgeIdx < 0) return false

        val available = from.troops.toInt()
        if (available < 2) return false
        val count = (available * pct.coerceIn(0.15f, 1.0f)).toInt().coerceAtLeast(1).coerceAtMost(available - 1)
        from.troops -= count

        val e = edges[edgeIdx]
        val reverse = (e.a != fromId)
        val (sx, sy, ang) = sampleBezier(e, 0f, reverse)
        val baseSpeed = 108f * from.type.speed * (1f + (from.lvl - 1) * 0.08f)
        val power = from.type.power * (1f + (from.lvl - 1) * 0.08f)

        troops.add(
            TroopGroup(
                id = nextTroopId++,
                owner = player,
                fromId = fromId,
                toId = toId,
                edgeIdx = edgeIdx,
                reverse = reverse,
                progress = 0.02f,
                count = count,
                speed = baseSpeed,
                power = power,
                x = sx,
                y = sy,
                angle = ang
            )
        )
        return true
    }

    fun upgradeNode(player: Int, nodeId: Int): Boolean {
        if (status != "playing") return false
        val node = nodes.firstOrNull { it.id == nodeId } ?: return false
        if (node.owner != player || node.lvl >= 3) return false
        val cost = node.upgradeCost
        val currentGold = goldMap[player] ?: 0f
        if (currentGold < cost) return false
        goldMap[player] = currentGold - cost
        node.lvl += 1
        fxBursts.add(FxBurst(node.x, node.y, Color(0xFFF7D97E), 0.55f, 0.55f, 52f))
        return true
    }

    fun step(dtRaw: Float) {
        val dt = dtRaw.coerceIn(0f, 0.05f)
        // Update visual bursts even if paused
        val burstIt = fxBursts.iterator()
        while (burstIt.hasNext()) {
            val b = burstIt.next()
            b.life -= dt
            if (b.life <= 0f) burstIt.remove()
        }
        val laserIt = lasers.iterator()
        while (laserIt.hasNext()) {
            val l = laserIt.next()
            l.ttl -= dt
            if (l.ttl <= 0f) laserIt.remove()
        }

        if (status != "playing") return
        tickCount++
        elapsed += dt

        // 1. Node troop growth, gold income, and laser tower defense
        for (n in nodes) {
            if (n.hitFlash > 0f) n.hitFlash = max(0f, n.hitFlash - dt * 3.5f)
            if (n.owner < 0) continue

            val cap = n.maxCap.toFloat()
            if (n.troops < cap) {
                val rate = 0.88f * n.type.prodRate * (1f + (n.lvl - 1) * 0.28f)
                n.troops = min(cap, n.troops + rate * dt)
            }
            val gRate = 0.72f * n.type.goldRate * (1f + (n.lvl - 1) * 0.22f)
            goldMap[n.owner] = (goldMap[n.owner] ?: 0f) + gRate * dt

            // Laser tower fires at closest enemy troop group in range
            if (n.type.hasLaser) {
                n.laserCooldown -= dt
                if (n.laserCooldown <= 0f) {
                    val range = n.type.laserRange + (n.lvl - 1) * 20f
                    var best: TroopGroup? = null
                    var bestDist = range
                    for (tr in troops) {
                        if (tr.owner == n.owner || tr.count <= 0) continue
                        val d = hypot(tr.x - n.x, tr.y - n.y)
                        if (d < bestDist) {
                            bestDist = d
                            best = tr
                        }
                    }
                    if (best != null) {
                        best.count -= 1
                        lasers.add(LaserBeam(n.x, n.y - 26f, best.x, best.y, n.owner, 0.20f))
                        n.laserCooldown = (0.72f - (n.lvl - 1) * 0.12f).coerceAtLeast(0.38f)
                        onLaserEvent?.invoke()
                    }
                }
            }
        }

        // 2. Troop marching along quadratic Bezier edges
        val arrived = ArrayList<TroopGroup>()
        val trIt = troops.iterator()
        while (trIt.hasNext()) {
            val tr = trIt.next()
            if (tr.count <= 0) {
                trIt.remove()
                continue
            }
            val e = edges[tr.edgeIdx]
            val len = max(1f, edgeLengths[tr.edgeIdx])
            val nextP = tr.progress + (tr.speed * dt) / len
            if (nextP >= 1f) {
                arrived.add(tr)
                trIt.remove()
            } else {
                val (nx, ny, nang) = sampleBezier(e, nextP, tr.reverse)
                val idx = troops.indexOf(tr)
                if (idx >= 0) {
                    troops[idx] = tr.copy(progress = nextP, x = nx, y = ny, angle = nang)
                }
            }
        }

        // 3. Mid-road skirmish when opposing groups cross on the same edge
        for (i in 0 until troops.size) {
            val a = troops[i]
            if (a.count <= 0) continue
            for (j in i + 1 until troops.size) {
                val b = troops[j]
                if (b.count <= 0 || a.owner == b.owner || a.edgeIdx != b.edgeIdx) continue
                if (hypot(a.x - b.x, a.y - b.y) < 26f) {
                    val dmgA = b.count * b.power
                    val dmgB = a.count * a.power
                    val remA = ((a.count * a.power - dmgA) / a.power).toInt().coerceAtLeast(0)
                    val remB = ((b.count * b.power - dmgB) / b.power).toInt().coerceAtLeast(0)
                    a.count = remA
                    b.count = remB
                    fxBursts.add(FxBurst((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f, Color(0xFFFDE047), 0.25f, 0.25f, 22f))
                }
            }
        }
        troops.removeAll { it.count <= 0 }

        // 4. Resolve arrivals at destination castles
        for (tr in arrived) {
            val target = nodes.firstOrNull { it.id == tr.toId } ?: continue
            if (target.owner == tr.owner) {
                target.troops = min(target.maxCap.toFloat() * 1.4f, target.troops + tr.count)
            } else {
                val atkStrength = tr.count * tr.power
                val defMult = target.type.def * (1f + (target.lvl - 1) * 0.10f)
                val defStrength = target.troops * defMult
                target.hitFlash = 1f
                if (atkStrength > defStrength) {
                    val remaining = ((atkStrength - defStrength) / tr.power).coerceAtLeast(1f)
                    val oldOwner = target.owner
                    target.owner = tr.owner
                    target.troops = remaining
                    goldMap[tr.owner] = (goldMap[tr.owner] ?: 0f) + if (oldOwner < 0) 14f else 26f
                    fxBursts.add(FxBurst(target.x, target.y, Factions.get(tr.owner).main, 0.5f, 0.5f, 58f))
                    onCaptureEvent?.invoke(target.id, tr.owner)
                } else {
                    target.troops = ((defStrength - atkStrength) / defMult).coerceAtLeast(0f)
                    fxBursts.add(FxBurst(target.x, target.y, Factions.get(tr.owner).light, 0.3f, 0.3f, 30f))
                }
            }
        }

        // 5. AI bots (single player only)
        if (!isMultiplayer) {
            stepAi(dt)
        }

        // 6. Victory / defeat check
        checkWinner()
    }

    private fun stepAi(dt: Float) {
        val activeOwners = aiTimers.keys.toList()
        val intervalBase = when (aiDifficulty) {
            "easy" -> 2.7f
            "hard" -> 1.15f
            else -> 1.85f
        }
        for (ai in activeOwners) {
            val t = (aiTimers[ai] ?: 1.5f) - dt
            if (t > 0f) {
                aiTimers[ai] = t
                continue
            }
            aiTimers[ai] = intervalBase * (0.75f + Random.nextFloat() * 0.5f)
            val myNodes = nodes.filter { it.owner == ai }
            if (myNodes.isEmpty()) continue

            // Try upgrading if rich
            val gold = goldMap[ai] ?: 0f
            val upgradable = myNodes.firstOrNull { it.lvl < 3 && gold >= it.upgradeCost + 10 }
            if (upgradable != null && Random.nextFloat() < 0.4f) {
                upgradeNode(ai, upgradable.id)
            }

            // Pick best launch node
            val launcher = myNodes.maxByOrNull { it.troops } ?: continue
            if (launcher.troops < 9f) continue

            val neighbors = connectedNodeIds(launcher.id).mapNotNull { id -> nodes.firstOrNull { it.id == id } }
            if (neighbors.isEmpty()) continue

            val enemyOrNeutral = neighbors.filter { it.owner != ai }
            val target = if (enemyOrNeutral.isNotEmpty()) {
                enemyOrNeutral.minByOrNull { n ->
                    val bias = if (n.owner < 0) -6f else 0f
                    n.troops * n.type.def + bias
                }
            } else {
                // Reinforce front line
                neighbors.minByOrNull { it.troops }
            }
            if (target != null) {
                val pct = if (launcher.troops > target.troops * 1.6f) 0.75f else 0.5f
                sendTroops(ai, launcher.id, target.id, pct)
            }
        }
    }

    private fun checkWinner() {
        val nodeOwners = nodes.map { it.owner }.filter { it >= 0 }.toSet()
        val troopOwners = troops.map { it.owner }.toSet()
        val alive = nodeOwners + troopOwners
        if (alive.size == 1) {
            val w = alive.first()
            winner = w
            status = when {
                w == 0 -> "win_0"
                isMultiplayer && w == 1 -> "win_1"
                else -> "win_ai"
            }
            onMatchEnd?.invoke(w)
        } else if (alive.isEmpty()) {
            winner = -1
            status = "win_ai"
            onMatchEnd?.invoke(-1)
        }
    }

    fun getNeighbors(nodeId: Int): Set<Int> = connectedNodeIds(nodeId).toSet()

    private fun connectedNodeIds(nodeId: Int): List<Int> {
        val list = ArrayList<Int>()
        for (e in edges) {
            if (e.a == nodeId) list.add(e.b)
            else if (e.b == nodeId) list.add(e.a)
        }
        return list
    }

    fun findEdgeIndex(a: Int, b: Int): Int {
        for (i in edges.indices) {
            val e = edges[i]
            if ((e.a == a && e.b == b) || (e.a == b && e.b == a)) return i
        }
        return -1
    }

    private fun computeBezierLength(e: EdgeDef): Float {
        val a = nodes.firstOrNull { it.id == e.a } ?: return 200f
        val b = nodes.firstOrNull { it.id == e.b } ?: return 200f
        var len = 0f
        var px = a.x
        var py = a.y
        val steps = 20
        for (i in 1..steps) {
            val u = i.toFloat() / steps
            val m = 1f - u
            val x = m * m * a.x + 2f * m * u * e.cx + u * u * b.x
            val y = m * m * a.y + 2f * m * u * e.cy + u * u * b.y
            len += hypot(x - px, y - py)
            px = x
            py = y
        }
        return max(1f, len)
    }

    private fun sampleBezier(e: EdgeDef, t: Float, reverse: Boolean): Triple<Float, Float, Float> {
        val a = nodes.firstOrNull { it.id == e.a } ?: return Triple(0f, 0f, 0f)
        val b = nodes.firstOrNull { it.id == e.b } ?: return Triple(0f, 0f, 0f)
        val u = (if (reverse) 1f - t else t).coerceIn(0f, 1f)
        val m = 1f - u
        val x = m * m * a.x + 2f * m * u * e.cx + u * u * b.x
        val y = m * m * a.y + 2f * m * u * e.cy + u * u * b.y
        val dx = 2f * m * (e.cx - a.x) + 2f * u * (b.x - e.cx)
        val dy = 2f * m * (e.cy - a.y) + 2f * u * (b.y - e.cy)
        val ang = atan2(if (reverse) -dy else dy, if (reverse) -dx else dx)
        return Triple(x, y, ang)
    }

    fun buildSnapshot(): GameSnapshot {
        val lv = currentLevel
        return GameSnapshot(
            tick = tickCount,
            elapsed = elapsed,
            levelId = lv?.id ?: 1,
            theme = lv?.theme ?: "kingdom",
            bgImage = lv?.bgImage ?: "royal_clean",
            status = status,
            winner = winner,
            pausedReason = pausedReason,
            goldByPlayer = goldMap.mapValues { it.value.toInt() },
            nodes = nodes.map { it.copy() },
            edges = edges.toList(),
            troops = troops.map { it.copy() },
            lasers = lasers.map { it.copy() }
        )
    }

    /**
     * Guest-side ONLY: applies authoritative host snapshot without simulating anything.
     */
    fun applyRemoteSnapshot(obj: JSONObject) {
        tickCount = obj.optInt("tick", tickCount)
        elapsed = obj.optDouble("elapsed", elapsed.toDouble()).toFloat()
        status = obj.optString("status", status)
        winner = obj.optInt("winner", winner)
        pausedReason = obj.optString("pausedReason", "")

        obj.optJSONObject("gold")?.let { g ->
            val keys = g.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                k.toIntOrNull()?.let { pid -> goldMap[pid] = g.optInt(k, 0).toFloat() }
            }
        }

        obj.optJSONArray("nodes")?.let { nArr ->
            for (i in 0 until nArr.length()) {
                val no = nArr.getJSONObject(i)
                val id = no.getInt("i")
                val target = nodes.firstOrNull { it.id == id } ?: continue
                target.owner = no.getInt("o")
                target.troops = no.getDouble("t").toFloat()
                target.lvl = no.getInt("l")
                target.hitFlash = no.optDouble("f", 0.0).toFloat()
            }
        }

        obj.optJSONArray("troops")?.let { tArr ->
            troops.clear()
            for (i in 0 until tArr.length()) {
                val to = tArr.getJSONObject(i)
                troops.add(
                    TroopGroup(
                        id = to.getInt("id"),
                        owner = to.getInt("o"),
                        fromId = to.getInt("fr"),
                        toId = to.getInt("to"),
                        edgeIdx = to.getInt("e"),
                        reverse = to.getBoolean("rv"),
                        progress = to.getDouble("p").toFloat(),
                        count = to.getInt("c"),
                        speed = to.getDouble("sp").toFloat(),
                        power = to.getDouble("pw").toFloat(),
                        x = to.getDouble("x").toFloat(),
                        y = to.getDouble("y").toFloat(),
                        angle = to.getDouble("a").toFloat()
                    )
                )
            }
        }

        obj.optJSONArray("lasers")?.let { lArr ->
            lasers.clear()
            for (i in 0 until lArr.length()) {
                val lo = lArr.getJSONObject(i)
                lasers.add(
                    LaserBeam(
                        fromX = lo.getDouble("fx").toFloat(),
                        fromY = lo.getDouble("fy").toFloat(),
                        toX = lo.getDouble("tx").toFloat(),
                        toY = lo.getDouble("ty").toFloat(),
                        owner = lo.getInt("o"),
                        ttl = lo.optDouble("ttl", 0.15).toFloat()
                    )
                )
            }
        }
    }
}
