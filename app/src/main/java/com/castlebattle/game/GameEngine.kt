package com.castlebattle.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Authoritative deterministic game simulation engine.
 * Runs locally for Single-Player mode and exclusively on the Host for Multiplayer mode.
 */
class GameEngine(private val random: Random = Random.Default) {

    var phase: GamePhase = GamePhase.WAITING
        private set
    var tick: Int = 0
        private set
    var countdownSec: Float = 0f
        private set
    var remainingSec: Float = GameConstants.MATCH_DURATION_SEC
        private set

    var leftHp: Int = GameConstants.CASTLE_MAX_HP
        private set
    var rightHp: Int = GameConstants.CASTLE_MAX_HP
        private set
    var leftGold: Float = GameConstants.START_GOLD
        private set
    var rightGold: Float = GameConstants.START_GOLD
        private set

    var winner: Team? = null
        private set
    var isDraw: Boolean = false
        private set
    var winReason: WinReason = WinReason.NONE
        private set

    var pauseReason: String = ""
        private set
    var pauseElapsedSec: Float = 0f
        private set
    private var pausedFromPhase: GamePhase = GamePhase.PLAYING

    var leftRematch: Boolean = false
    var rightRematch: Boolean = false

    val units = mutableListOf<UnitState>()
    val projectiles = mutableListOf<ProjectileState>()

    private val eventRing = ArrayDeque<FxEvent>(24)
    private var nextEventSeq = 1
    private var nextUnitId = 1
    private var nextProjectileId = 1

    private var leftSpawnCd = 0f
    private var rightSpawnCd = 0f

    // AI Bot state (single-player only)
    private var botThinkTimer = 1.0f
    private var botSavingFor: UnitType? = null

    val isFrenzy: Boolean
        get() = remainingSec <= GameConstants.FRENZY_THRESHOLD_SEC && remainingSec > 0f

    fun resetForWaiting() {
        clearMatchState()
        phase = GamePhase.WAITING
    }

    fun startCountdown(durationSec: Float = GameConstants.COUNTDOWN_DURATION_SEC) {
        clearMatchState()
        phase = GamePhase.COUNTDOWN
        countdownSec = durationSec
    }

    fun resumeWithCountdown(durationSec: Float = GameConstants.RESUME_COUNTDOWN_SEC) {
        if (phase != GamePhase.PAUSED) return
        pauseReason = ""
        pauseElapsedSec = 0f
        if (pausedFromPhase == GamePhase.PLAYING || pausedFromPhase == GamePhase.COUNTDOWN) {
            phase = GamePhase.COUNTDOWN
            countdownSec = durationSec
        } else {
            phase = pausedFromPhase
        }
    }

    fun pause(reason: String) {
        if (phase == GamePhase.PAUSED || phase == GamePhase.GAME_OVER || phase == GamePhase.WAITING) return
        pausedFromPhase = phase
        pauseReason = reason
        pauseElapsedSec = 0f
        phase = GamePhase.PAUSED
    }

    fun forceOpponentLeft(loser: Team) {
        if (phase == GamePhase.GAME_OVER) return
        winner = loser.opponent()
        isDraw = false
        winReason = WinReason.OPPONENT_LEFT
        phase = GamePhase.GAME_OVER
    }

    private fun clearMatchState() {
        tick = 0
        countdownSec = 0f
        remainingSec = GameConstants.MATCH_DURATION_SEC
        leftHp = GameConstants.CASTLE_MAX_HP
        rightHp = GameConstants.CASTLE_MAX_HP
        leftGold = GameConstants.START_GOLD
        rightGold = GameConstants.START_GOLD
        winner = null
        isDraw = false
        winReason = WinReason.NONE
        pauseReason = ""
        pauseElapsedSec = 0f
        leftRematch = false
        rightRematch = false
        units.clear()
        projectiles.clear()
        eventRing.clear()
        leftSpawnCd = 0f
        rightSpawnCd = 0f
        botThinkTimer = 1.0f
        botSavingFor = null
    }

    fun getSpawnCooldown(team: Team): Float = if (team == Team.LEFT) leftSpawnCd else rightSpawnCd

    fun requestSpawn(team: Team, type: UnitType, ignoreCooldown: Boolean = false): Boolean {
        if (phase != GamePhase.PLAYING) return false
        val cd = if (team == Team.LEFT) leftSpawnCd else rightSpawnCd
        if (!ignoreCooldown && cd > 0f) return false
        val gold = if (team == Team.LEFT) leftGold else rightGold
        if (gold < type.cost) return false

        if (team == Team.LEFT) {
            leftGold -= type.cost
            leftSpawnCd = GameConstants.SPAWN_COOLDOWN_SEC
        } else {
            rightGold -= type.cost
            rightSpawnCd = GameConstants.SPAWN_COOLDOWN_SEC
        }

        val spawnX = if (team == Team.LEFT) GameConstants.LEFT_SPAWN_X else GameConstants.RIGHT_SPAWN_X
        val lane = (random.nextFloat() * 1.6f) - 0.8f
        val unit = UnitState(
            id = nextUnitId++,
            team = team,
            type = type,
            x = spawnX,
            hp = type.maxHp,
            maxHp = type.maxHp,
            lane = lane,
            animPhase = random.nextFloat() * 6.28f
        )
        units.add(unit)
        emitEvent(FxEventType.UNIT_SPAWN, team, spawnX, lane, type.id)
        return true
    }

    fun step(rawDt: Float, enableAi: Boolean = false, difficulty: BotDifficulty = BotDifficulty.NORMAL) {
        val dt = rawDt.coerceIn(0f, 0.05f)
        if (dt <= 0f) return

        when (phase) {
            GamePhase.WAITING, GamePhase.GAME_OVER -> return
            GamePhase.PAUSED -> {
                pauseElapsedSec += dt
                return
            }
            GamePhase.COUNTDOWN -> {
                countdownSec -= dt
                if (countdownSec <= 0f) {
                    countdownSec = 0f
                    phase = GamePhase.PLAYING
                }
                tick++
                return
            }
            GamePhase.PLAYING -> Unit
        }

        tick++
        remainingSec = max(0f, remainingSec - dt)
        leftSpawnCd = max(0f, leftSpawnCd - dt)
        rightSpawnCd = max(0f, rightSpawnCd - dt)

        val goldRate = if (isFrenzy) GameConstants.FRENZY_GOLD_PER_SEC else GameConstants.NORMAL_GOLD_PER_SEC
        leftGold = min(GameConstants.MAX_GOLD, leftGold + goldRate * dt)
        val rightGoldRate = if (enableAi) goldRate * difficulty.goldBonus else goldRate
        rightGold = min(GameConstants.MAX_GOLD, rightGold + rightGoldRate * dt)

        if (enableAi) {
            updateBot(dt, difficulty)
        }

        updateUnits(dt)
        updateProjectiles(dt)

        // Remove dead units and emit death FX
        val iterator = units.iterator()
        while (iterator.hasNext()) {
            val u = iterator.next()
            if (u.hp <= 0) {
                emitEvent(FxEventType.UNIT_DEATH, u.team, u.x, u.lane, u.type.id)
                iterator.remove()
            }
        }

        checkWinConditions()
    }

    private fun updateUnits(dt: Float) {
        for (unit in units) {
            if (unit.hp <= 0) continue
            unit.hitFlash = max(0f, unit.hitFlash - dt * 4f)
            unit.attackTimer = max(0f, unit.attackTimer - dt)

            val enemyCastleFront = if (unit.team == Team.LEFT) {
                GameConstants.RIGHT_CASTLE_FRONT
            } else {
                GameConstants.LEFT_CASTLE_FRONT
            }
            val distToCastle = abs(enemyCastleFront - unit.x)

            // Find closest living enemy unit in front/nearby
            var closestEnemy: UnitState? = null
            var closestDist = Float.MAX_VALUE
            for (other in units) {
                if (other.team == unit.team || other.hp <= 0) continue
                val d = abs(other.x - unit.x)
                val inFront = if (unit.team == Team.LEFT) other.x >= unit.x - 16f else other.x <= unit.x + 16f
                if (inFront && d < closestDist) {
                    closestDist = d
                    closestEnemy = other
                }
            }

            val enemyInRange = closestEnemy != null && closestDist <= unit.type.range + closestEnemy.type.radius
            val castleInRange = distToCastle <= unit.type.range + 6f

            if (enemyInRange || castleInRange) {
                unit.attacking = true
                if (unit.attackTimer <= 0f) {
                    unit.attackTimer = unit.type.attackCooldown
                    if (unit.type.isRanged) {
                        val targetId = if (enemyInRange) closestEnemy!!.id else -1
                        val targetX = if (enemyInRange) closestEnemy!!.x else enemyCastleFront
                        val travelDist = abs(targetX - unit.x)
                        val dur = (travelDist / 380f).coerceIn(0.22f, 0.62f)
                        projectiles.add(
                            ProjectileState(
                                id = nextProjectileId++,
                                team = unit.team,
                                startX = unit.x,
                                targetX = targetX,
                                targetId = targetId,
                                damage = unit.type.damage,
                                lane = unit.lane,
                                duration = dur
                            )
                        )
                        emitEvent(FxEventType.ARROW_FIRE, unit.team, unit.x, unit.lane, 0)
                    } else {
                        if (enemyInRange) {
                            applyUnitDamage(closestEnemy!!, unit.type.damage)
                            emitEvent(FxEventType.MELEE_HIT, unit.team, closestEnemy.x, closestEnemy.lane, unit.type.damage)
                        } else {
                            applyCastleDamage(unit.team.opponent(), unit.type.damage, enemyCastleFront, unit.lane)
                        }
                    }
                }
            } else {
                unit.attacking = false
                val dir = if (unit.team == Team.LEFT) 1f else -1f
                unit.x += dir * unit.type.speed * dt
                unit.x = unit.x.coerceIn(GameConstants.LEFT_CASTLE_FRONT - 6f, GameConstants.RIGHT_CASTLE_FRONT + 6f)
                unit.animPhase += dt * (unit.type.speed / 12f)
            }
        }
    }

    private fun updateProjectiles(dt: Float) {
        val it = projectiles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.progress += dt / p.duration
            if (p.progress >= 1f) {
                if (p.targetId == -1) {
                    applyCastleDamage(p.team.opponent(), p.damage, p.targetX, p.lane)
                } else {
                    val target = units.firstOrNull { it.id == p.targetId && it.hp > 0 }
                    if (target != null) {
                        applyUnitDamage(target, p.damage)
                        emitEvent(FxEventType.ARROW_HIT, p.team, target.x, target.lane, p.damage)
                    } else {
                        // Arrow falls slightly short or hits nearby enemy if target already died
                        val fallback = units.firstOrNull {
                            it.team != p.team && it.hp > 0 && abs(it.x - p.targetX) < 38f
                        }
                        if (fallback != null) {
                            applyUnitDamage(fallback, p.damage)
                            emitEvent(FxEventType.ARROW_HIT, p.team, fallback.x, fallback.lane, p.damage)
                        }
                    }
                }
                it.remove()
            }
        }
    }

    private fun applyUnitDamage(target: UnitState, amount: Int) {
        target.hp = max(0, target.hp - amount)
        target.hitFlash = 1f
    }

    private fun applyCastleDamage(targetTeam: Team, amount: Int, hitX: Float, lane: Float) {
        if (targetTeam == Team.LEFT) {
            leftHp = max(0, leftHp - amount)
        } else {
            rightHp = max(0, rightHp - amount)
        }
        emitEvent(FxEventType.CASTLE_HIT, targetTeam, hitX, lane, amount)
    }

    private fun checkWinConditions() {
        when {
            leftHp <= 0 && rightHp <= 0 -> {
                winner = null
                isDraw = true
                winReason = WinReason.DESTROYED
                phase = GamePhase.GAME_OVER
            }
            rightHp <= 0 -> {
                winner = Team.LEFT
                isDraw = false
                winReason = WinReason.DESTROYED
                phase = GamePhase.GAME_OVER
            }
            leftHp <= 0 -> {
                winner = Team.RIGHT
                isDraw = false
                winReason = WinReason.DESTROYED
                phase = GamePhase.GAME_OVER
            }
            remainingSec <= 0f -> {
                winReason = WinReason.TIME_UP
                phase = GamePhase.GAME_OVER
                when {
                    leftHp > rightHp -> {
                        winner = Team.LEFT
                        isDraw = false
                    }
                    rightHp > leftHp -> {
                        winner = Team.RIGHT
                        isDraw = false
                    }
                    else -> {
                        winner = null
                        isDraw = true
                    }
                }
            }
        }
    }

    private fun updateBot(dt: Float, difficulty: BotDifficulty) {
        botThinkTimer -= dt
        if (botThinkTimer > 0f) return
        botThinkTimer = difficulty.thinkInterval * (0.8f + random.nextFloat() * 0.45f)

        val dangerUnits = units.count { it.team == Team.LEFT && it.x > 520f }
        val botUnits = units.count { it.team == Team.RIGHT }

        // If player is rushing close to bot castle, defend immediately with affordable unit
        if (dangerUnits > 0 && rightHp < GameConstants.CASTLE_MAX_HP * 0.92f) {
            val pick = when {
                rightGold >= UnitType.KNIGHT.cost && dangerUnits >= 2 -> UnitType.KNIGHT
                rightGold >= UnitType.ARCHER.cost && botUnits > 0 -> UnitType.ARCHER
                rightGold >= UnitType.SWORDSMAN.cost -> UnitType.SWORDSMAN
                else -> null
            }
            if (pick != null) {
                requestSpawn(Team.RIGHT, pick)
                botSavingFor = null
            }
            return
        }

        // Save-and-push strategy
        val saving = botSavingFor
        if (saving != null) {
            if (rightGold >= saving.cost) {
                requestSpawn(Team.RIGHT, saving)
                botSavingFor = null
            }
            return
        }

        val choiceRoll = random.nextFloat()
        val desired = when {
            isFrenzy && choiceRoll < 0.30f -> UnitType.GIANT
            choiceRoll < 0.16f -> UnitType.GIANT
            choiceRoll < 0.42f -> UnitType.KNIGHT
            choiceRoll < 0.72f -> UnitType.ARCHER
            else -> UnitType.SWORDSMAN
        }

        if (rightGold >= desired.cost) {
            requestSpawn(Team.RIGHT, desired)
        } else if (difficulty != BotDifficulty.EASY && rightGold >= UnitType.SWORDSMAN.cost && botUnits < 2) {
            requestSpawn(Team.RIGHT, UnitType.SWORDSMAN)
        } else {
            botSavingFor = desired
        }
    }

    private fun emitEvent(type: FxEventType, team: Team, x: Float, lane: Float, value: Int) {
        if (eventRing.size >= 24) eventRing.removeFirst()
        eventRing.addLast(FxEvent(nextEventSeq++, type, team, x, lane, value))
    }

    fun buildSnapshot(): GameSnapshot {
        return GameSnapshot(
            tick = tick,
            phase = phase,
            countdownSec = countdownSec,
            remainingSec = remainingSec,
            leftHp = leftHp,
            rightHp = rightHp,
            leftGold = leftGold,
            rightGold = rightGold,
            frenzy = isFrenzy,
            winner = winner,
            isDraw = isDraw,
            winReason = winReason,
            pauseReason = pauseReason,
            pauseElapsedSec = pauseElapsedSec.toInt(),
            leftRematch = leftRematch,
            rightRematch = rightRematch,
            units = units.map {
                UnitSnapshot(
                    id = it.id,
                    team = it.team,
                    type = it.type,
                    x = it.x,
                    hp = it.hp,
                    maxHp = it.maxHp,
                    lane = it.lane,
                    attacking = it.attacking,
                    attackTimer = it.attackTimer
                )
            },
            projectiles = projectiles.map {
                ProjectileSnapshot(
                    id = it.id,
                    team = it.team,
                    startX = it.startX,
                    targetX = it.targetX,
                    lane = it.lane,
                    progress = it.progress
                )
            },
            recentEvents = eventRing.toList()
        )
    }
}
