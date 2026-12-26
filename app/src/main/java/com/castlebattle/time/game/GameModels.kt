package com.castlebattle.time.game

import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

const val WORLD_WIDTH = 1280f
const val WORLD_HEIGHT = 720f

enum class NodeType(
    val id: String,
    val labelAr: String,
    val badgeAr: String,
    val prodRate: Float,
    val upgradeRate: Float,
    val cap: Int,
    val power: Float,
    val def: Float,
    val speed: Float,
    val goldRate: Float,
    val laserRange: Float = 0f,
    val hasLaser: Boolean = false
) {
    CASTLE(
        id = "castle",
        labelAr = "القلعة العادية",
        badgeAr = "تكاثر +30%",
        prodRate = 1.30f,
        upgradeRate = 1.30f,
        cap = 60,
        power = 1.0f,
        def = 1.0f,
        speed = 1.0f,
        goldRate = 1.25f
    ),
    HORNED(
        id = "horned",
        labelAr = "قلعة أبو قرون",
        badgeAr = "قوة ×2",
        prodRate = 0.92f,
        upgradeRate = 1.0f,
        cap = 60,
        power = 2.0f,
        def = 1.05f,
        speed = 1.0f,
        goldRate = 1.35f
    ),
    SWIFT(
        id = "swift",
        labelAr = "قلعة السرعة",
        badgeAr = "سرعة ×2",
        prodRate = 0.95f,
        upgradeRate = 1.0f,
        cap = 55,
        power = 1.0f,
        def = 1.0f,
        speed = 2.0f,
        goldRate = 1.35f
    ),
    FORTIFIED(
        id = "fortified",
        labelAr = "برج الليزر الدفاعي",
        badgeAr = "دفاع +30% · ليزر",
        prodRate = 0.90f,
        upgradeRate = 1.0f,
        cap = 70,
        power = 1.0f,
        def = 1.30f,
        speed = 1.0f,
        goldRate = 1.40f,
        laserRange = 175f,
        hasLaser = true
    );

    companion object {
        fun fromId(raw: String): NodeType = when (raw) {
            "horned" -> HORNED
            "swift" -> SWIFT
            "fortified" -> FORTIFIED
            else -> CASTLE
        }
    }
}

data class FactionColor(
    val id: Int,
    val nameAr: String,
    val main: Color,
    val light: Color,
    val dark: Color,
    val banner: Color
)

object Factions {
    val NEUTRAL = FactionColor(
        id = -1,
        nameAr = "محايد",
        main = Color(0xFF9CA3AF),
        light = Color(0xFFE5E7EB),
        dark = Color(0xFF4B5563),
        banner = Color(0xFF6B7280)
    )

    val PALETTE = listOf(
        FactionColor(0, "الأزرق الملكي", Color(0xFF2563EB), Color(0xFF93C5FD), Color(0xFF1E3A8A), Color(0xFF3B82F6)),
        FactionColor(1, "الأحمر القرمزي", Color(0xFFDC2626), Color(0xFFFCA5A5), Color(0xFF7F1D1D), Color(0xFFEF4444)),
        FactionColor(2, "الأخضر الزمردي", Color(0xFF16A34A), Color(0xFF86EFAC), Color(0xFF14532D), Color(0xFF22C55E)),
        FactionColor(3, "البنفسجي الإمبراطوري", Color(0xFF9333EA), Color(0xFFD8B4FE), Color(0xFF581C87), Color(0xFFA855F7))
    )

    fun get(owner: Int): FactionColor = if (owner in PALETTE.indices) PALETTE[owner] else NEUTRAL
}

data class BiomeStyle(
    val roadOuter: Color,
    val roadFill: Color,
    val roadRim: Color,
    val bgTop: Color,
    val bgBottom: Color
)

object Biomes {
    fun styleFor(theme: String): BiomeStyle = when (theme) {
        "village" -> BiomeStyle(Color(0xFF4A321A), Color(0xFFD8B578), Color(0xFFF5DFA4), Color(0xFF35A63F), Color(0xFF1E7128))
        "snow", "glacial_tundra" -> BiomeStyle(Color(0xFF1E3A52), Color(0xFFD7EEFC), Color(0xFF7DD3FC), Color(0xFFDCECF7), Color(0xFF6C8294))
        "real_alps_citadel" -> BiomeStyle(Color(0xFF25394B), Color(0xFFCBD5E1), Color(0xFFC4DCED), Color(0xFF8EA59F), Color(0xFF52696C))
        "volcano", "volcanic_magma", "real_volcanic_caldera" -> BiomeStyle(Color(0xFF1A0C0A), Color(0xFF4D3F3A), Color(0xFFFB923C), Color(0xFF3B333A), Color(0xFF14100F))
        "hell" -> BiomeStyle(Color(0xFF120508), Color(0xFF382A2E), Color(0xFFEF4444), Color(0xFF231315), Color(0xFF12080A))
        "iron_wasteland" -> BiomeStyle(Color(0xFF17171A), Color(0xFF595E62), Color(0xFFF59E0B), Color(0xFF3A3F42), Color(0xFF1B1E20))
        "blood_canyon" -> BiomeStyle(Color(0xFF2C1010), Color(0xFFD8946E), Color(0xFF991B1B), Color(0xFF9C4F33), Color(0xFF5C2817))
        "desert", "golden_oasis" -> BiomeStyle(Color(0xFF6B3F12), Color(0xFFE8C47A), Color(0xFFD99B38), Color(0xFFF0AD38), Color(0xFFA96E22))
        "real_petra_canyon" -> BiomeStyle(Color(0xFF4A2018), Color(0xFFE6B893), Color(0xFFD4906A), Color(0xFFC98762), Color(0xFF854A30))
        "real_nile_delta" -> BiomeStyle(Color(0xFF3B3116), Color(0xFFEBD39B), Color(0xFFC8AA68), Color(0xFF72943F), Color(0xFF415C22))
        "swamp" -> BiomeStyle(Color(0xFF0D1C13), Color(0xFF424F3C), Color(0xFF4ADE80), Color(0xFF183324), Color(0xFF0D1D15))
        "haunted_forest" -> BiomeStyle(Color(0xFF120D1F), Color(0xFF474B44), Color(0xFFA855F7), Color(0xFF232E25), Color(0xFF111713))
        "crystal_abyss" -> BiomeStyle(Color(0xFF120B2E), Color(0xFF3B3668), Color(0xFFC084FC), Color(0xFF1D1B38), Color(0xFF0E0D1E))
        "royal_marble", "imperial_plateau" -> BiomeStyle(Color(0xFF594318), Color(0xFFEFE4C4), Color(0xFFFACC15), Color(0xFF8DA046), Color(0xFF536324))
        "imperial_andalus" -> BiomeStyle(Color(0xFF124242), Color(0xFFEAD4A4), Color(0xFFE5B24C), Color(0xFF7EA045), Color(0xFF4C6B26))
        "sakura_citadel" -> BiomeStyle(Color(0xFF4A2232), Color(0xFFDFD0B2), Color(0xFFF9A8D4), Color(0xFF6FA048), Color(0xFF3F6828))
        "real_emerald_highlands" -> BiomeStyle(Color(0xFF152D1D), Color(0xFFA8A293), Color(0xFFBBF7D0), Color(0xFF4D7C44), Color(0xFF274728))
        else -> BiomeStyle(Color(0xFF2C2114), Color(0xFFB7A994), Color(0xFFC89B3C), Color(0xFF2EA043), Color(0xFF1A6E2B))
    }
}

data class LevelDef(
    val id: Int,
    val name: String,
    val desc: String,
    val diff: String,
    val startGold: Int,
    val theme: String,
    val bgImage: String,
    val nodes: List<NodeDef>,
    val edges: List<EdgeDef>
)

data class NodeDef(
    val id: Int,
    val x: Float,
    val y: Float,
    val type: NodeType,
    val presetOwner: Int,
    val troops: Float,
    val lvl: Int
)

data class EdgeDef(
    val a: Int,
    val b: Int,
    val cx: Float,
    val cy: Float,
    val roadType: String
)

data class GameNode(
    val id: Int,
    val x: Float,
    val y: Float,
    val type: NodeType,
    var owner: Int,
    var troops: Float,
    var lvl: Int = 1,
    var laserCooldown: Float = 0f,
    var hitFlash: Float = 0f
) {
    val maxCap: Int get() = (type.cap * (1f + (lvl - 1) * 0.35f)).toInt()
    val upgradeCost: Int get() = when (lvl) {
        1 -> 30
        2 -> 55
        else -> 999
    }
}

data class TroopGroup(
    val id: Int,
    val owner: Int,
    val fromId: Int,
    val toId: Int,
    val edgeIdx: Int,
    val reverse: Boolean,
    var progress: Float, // 0..1
    var count: Int,
    val speed: Float,
    val power: Float,
    val x: Float,
    val y: Float,
    val angle: Float
)

data class LaserBeam(
    val fromX: Float,
    val fromY: Float,
    val toX: Float,
    val toY: Float,
    val owner: Int,
    var ttl: Float = 0.22f
)

data class FxBurst(
    val x: Float,
    val y: Float,
    val color: Color,
    var life: Float = 0.45f,
    val maxLife: Float = 0.45f,
    val radius: Float = 42f
)

data class GameSnapshot(
    val tick: Int = 0,
    val elapsed: Float = 0f,
    val levelId: Int = 1,
    val theme: String = "kingdom",
    val bgImage: String = "royal_clean",
    val status: String = "playing", // playing, paused, win_0, win_1, win_ai
    val winner: Int = -1,
    val pausedReason: String = "",
    val goldByPlayer: Map<Int, Int> = emptyMap(),
    val nodes: List<GameNode> = emptyList(),
    val edges: List<EdgeDef> = emptyList(),
    val troops: List<TroopGroup> = emptyList(),
    val lasers: List<LaserBeam> = emptyList()
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("tick", tick)
        obj.put("elapsed", elapsed.toDouble())
        obj.put("levelId", levelId)
        obj.put("theme", theme)
        obj.put("bgImage", bgImage)
        obj.put("status", status)
        obj.put("winner", winner)
        obj.put("pausedReason", pausedReason)

        val golds = JSONObject()
        goldByPlayer.forEach { (k, v) -> golds.put(k.toString(), v) }
        obj.put("gold", golds)

        val nArr = JSONArray()
        for (n in nodes) {
            val no = JSONObject()
            no.put("i", n.id)
            no.put("o", n.owner)
            no.put("t", n.troops.toDouble())
            no.put("l", n.lvl)
            no.put("f", n.hitFlash.toDouble())
            nArr.put(no)
        }
        obj.put("nodes", nArr)

        val tArr = JSONArray()
        for (tr in troops) {
            val to = JSONObject()
            to.put("id", tr.id)
            to.put("o", tr.owner)
            to.put("fr", tr.fromId)
            to.put("to", tr.toId)
            to.put("e", tr.edgeIdx)
            to.put("rv", tr.reverse)
            to.put("p", tr.progress.toDouble())
            to.put("c", tr.count)
            to.put("sp", tr.speed.toDouble())
            to.put("pw", tr.power.toDouble())
            to.put("x", tr.x.toDouble())
            to.put("y", tr.y.toDouble())
            to.put("a", tr.angle.toDouble())
            tArr.put(to)
        }
        obj.put("troops", tArr)

        val lArr = JSONArray()
        for (l in lasers) {
            val lo = JSONObject()
            lo.put("fx", l.fromX.toDouble())
            lo.put("fy", l.fromY.toDouble())
            lo.put("tx", l.toX.toDouble())
            lo.put("ty", l.toY.toDouble())
            lo.put("o", l.owner)
            lo.put("ttl", l.ttl.toDouble())
            lArr.put(lo)
        }
        obj.put("lasers", lArr)
        return obj
    }
}
