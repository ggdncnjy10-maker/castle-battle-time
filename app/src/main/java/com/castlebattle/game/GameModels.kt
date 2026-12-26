package com.castlebattle.game

object GameConstants {
    const val WORLD_WIDTH = 1000f
    const val LEFT_CASTLE_FRONT = 108f
    const val RIGHT_CASTLE_FRONT = 892f
    const val LEFT_SPAWN_X = 118f
    const val RIGHT_SPAWN_X = 882f

    const val CASTLE_MAX_HP = 1000
    const val MATCH_DURATION_SEC = 180f
    const val FRENZY_THRESHOLD_SEC = 60f

    const val START_GOLD = 120f
    const val MAX_GOLD = 500f
    const val NORMAL_GOLD_PER_SEC = 18f
    const val FRENZY_GOLD_PER_SEC = 30f

    const val COUNTDOWN_DURATION_SEC = 3.2f
    const val RESUME_COUNTDOWN_SEC = 2.2f
    const val SPAWN_COOLDOWN_SEC = 0.35f
}

enum class Team(val id: Int, val labelAr: String) {
    LEFT(0, "الأزرق"),
    RIGHT(1, "الأحمر");

    fun opponent(): Team = if (this == LEFT) RIGHT else LEFT

    companion object {
        fun fromId(id: Int): Team = if (id == 0) LEFT else RIGHT
    }
}

enum class UnitType(
    val id: Int,
    val nameAr: String,
    val shortRoleAr: String,
    val cost: Int,
    val maxHp: Int,
    val damage: Int,
    val speed: Float,
    val range: Float,
    val attackCooldown: Float,
    val radius: Float,
    val isRanged: Boolean = false
) {
    SWORDSMAN(
        id = 0,
        nameAr = "جندي سيف",
        shortRoleAr = "رخيص وسريع",
        cost = 30,
        maxHp = 95,
        damage = 16,
        speed = 88f,
        range = 30f,
        attackCooldown = 0.85f,
        radius = 16f
    ),
    ARCHER(
        id = 1,
        nameAr = "رامي سهام",
        shortRoleAr = "ضربة بعيدة",
        cost = 55,
        maxHp = 60,
        damage = 20,
        speed = 70f,
        range = 175f,
        attackCooldown = 1.15f,
        radius = 15f,
        isRanged = true
    ),
    KNIGHT(
        id = 2,
        nameAr = "فارس",
        shortRoleAr = "قوي وسريع",
        cost = 110,
        maxHp = 260,
        damage = 42,
        speed = 102f,
        range = 36f,
        attackCooldown = 1.0f,
        radius = 22f
    ),
    GIANT(
        id = 3,
        nameAr = "عملاق",
        shortRoleAr = "بطيء ودم كثير",
        cost = 175,
        maxHp = 560,
        damage = 68,
        speed = 44f,
        range = 42f,
        attackCooldown = 1.45f,
        radius = 28f
    );

    companion object {
        fun fromId(id: Int): UnitType = entries.firstOrNull { it.id == id } ?: SWORDSMAN
        fun fromNameSafe(name: String): UnitType? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

enum class GamePhase {
    WAITING,
    COUNTDOWN,
    PLAYING,
    PAUSED,
    GAME_OVER
}

enum class WinReason {
    NONE,
    DESTROYED,
    TIME_UP,
    OPPONENT_LEFT
}

enum class BotDifficulty(val labelAr: String, val thinkInterval: Float, val goldBonus: Float) {
    EASY("سهل", 2.3f, 0.78f),
    NORMAL("متوسط", 1.35f, 0.98f),
    HARD("صعب", 0.75f, 1.15f)
}

enum class AppMode {
    MENU,
    SINGLE_PLAYER,
    MULTI_HOST,
    MULTI_GUEST
}

data class UnitState(
    val id: Int,
    val team: Team,
    val type: UnitType,
    var x: Float,
    var hp: Int,
    val maxHp: Int,
    val lane: Float, // -1f..1f vertical lane offset for visual crowding
    var attacking: Boolean = false,
    var attackTimer: Float = 0f,
    var hitFlash: Float = 0f,
    var animPhase: Float = 0f
)

data class ProjectileState(
    val id: Int,
    val team: Team,
    val startX: Float,
    val targetX: Float,
    val targetId: Int, // -1 means target is enemy castle
    val damage: Int,
    val lane: Float,
    var progress: Float = 0f,
    val duration: Float = 0.45f
)

enum class FxEventType(val id: Int) {
    MELEE_HIT(0),
    ARROW_FIRE(1),
    ARROW_HIT(2),
    CASTLE_HIT(3),
    UNIT_SPAWN(4),
    UNIT_DEATH(5);

    companion object {
        fun fromId(id: Int): FxEventType = entries.firstOrNull { it.id == id } ?: MELEE_HIT
    }
}

data class FxEvent(
    val seq: Int,
    val type: FxEventType,
    val team: Team,
    val x: Float,
    val lane: Float,
    val value: Int = 0
)

data class FloatingText(
    val id: Int,
    val text: String,
    var x: Float,
    var lane: Float,
    var age: Float = 0f,
    val duration: Float = 0.85f,
    val colorArgb: Long = 0xFFFFFFFF
)

data class Particle(
    var x: Float,
    var yOffset: Float,
    var vx: Float,
    var vy: Float,
    var size: Float,
    var age: Float = 0f,
    val duration: Float = 0.45f,
    val colorArgb: Long = 0xFFFFD54F
)

data class GameSnapshot(
    val tick: Int = 0,
    val phase: GamePhase = GamePhase.WAITING,
    val countdownSec: Float = 0f,
    val remainingSec: Float = GameConstants.MATCH_DURATION_SEC,
    val leftHp: Int = GameConstants.CASTLE_MAX_HP,
    val rightHp: Int = GameConstants.CASTLE_MAX_HP,
    val leftGold: Float = GameConstants.START_GOLD,
    val rightGold: Float = GameConstants.START_GOLD,
    val frenzy: Boolean = false,
    val winner: Team? = null,
    val isDraw: Boolean = false,
    val winReason: WinReason = WinReason.NONE,
    val pauseReason: String = "",
    val pauseElapsedSec: Int = 0,
    val leftRematch: Boolean = false,
    val rightRematch: Boolean = false,
    val units: List<UnitSnapshot> = emptyList(),
    val projectiles: List<ProjectileSnapshot> = emptyList(),
    val recentEvents: List<FxEvent> = emptyList()
)

data class UnitSnapshot(
    val id: Int,
    val team: Team,
    val type: UnitType,
    val x: Float,
    val hp: Int,
    val maxHp: Int,
    val lane: Float,
    val attacking: Boolean,
    val attackTimer: Float
)

data class ProjectileSnapshot(
    val id: Int,
    val team: Team,
    val startX: Float,
    val targetX: Float,
    val lane: Float,
    val progress: Float
)

data class MatchUiState(
    val mode: AppMode = AppMode.MENU,
    val localTeam: Team = Team.LEFT,
    val snapshot: GameSnapshot = GameSnapshot(),
    val spawnCooldownLeft: Float = 0f,
    val difficulty: BotDifficulty = BotDifficulty.NORMAL,
    val muted: Boolean = false,
    val statusMessage: String = "",
    val hostIps: List<String> = emptyList(),
    val selectedHostIp: String = "",
    val joinCode: String = "",
    val qrPayload: String = "",
    val port: Int = NetworkConstants.PORT,
    val peerConnected: Boolean = false,
    val reconnecting: Boolean = false,
    val reconnectAttempt: Int = 0,
    val errorBanner: String = ""
)

object NetworkConstants {
    const val PORT = 47821
    const val DISCOVERY_PORT = 47822
    const val DISCOVERY_QUERY = "CBT1_DISCOVER"
    const val DISCOVERY_REPLY = "CBT1_HERE"
    const val PROTOCOL_VERSION = 1
    const val SNAPSHOT_INTERVAL_MS = 66L // ~15 snapshots per second
    const val PING_INTERVAL_MS = 1000L
    const val PEER_TIMEOUT_MS = 2800L
    const val RECONNECT_INTERVAL_MS = 1200L
    const val MAX_RECONNECT_WAIT_SEC = 35
    const val QR_PREFIX = "CBT1"
}
