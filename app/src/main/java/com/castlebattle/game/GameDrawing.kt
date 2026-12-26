package com.castlebattle.game

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

object TeamColors {
    val blueMain = Color(0xFF2563EB)
    val blueLight = Color(0xFF60A5FA)
    val blueDark = Color(0xFF1E3A8A)
    val redMain = Color(0xFFDC2626)
    val redLight = Color(0xFFF87171)
    val redDark = Color(0xFF7F1D1D)
    val gold = Color(0xFFFBBF24)
    val stoneLight = Color(0xFFD6D3D1)
    val stoneMid = Color(0xFFA8A29E)
    val stoneDark = Color(0xFF57534E)

    fun main(team: Team) = if (team == Team.LEFT) blueMain else redMain
    fun light(team: Team) = if (team == Team.LEFT) blueLight else redLight
    fun dark(team: Team) = if (team == Team.LEFT) blueDark else redDark
}

fun DrawScope.drawBattlefield(
    snapshot: GameSnapshot,
    localTeam: Team,
    timeSec: Float,
    particles: List<Particle>,
    floatingTexts: List<FloatingText>,
    leftHitShake: Float,
    rightHitShake: Float,
    unitDisplayX: (UnitSnapshot) -> Float = { it.x },
    drawTextCallback: (text: String, x: Float, y: Float, color: Color, sizePx: Float, alpha: Float) -> Unit
) {
    val w = size.width
    val h = size.height
    val scaleX = w / GameConstants.WORLD_WIDTH
    val groundY = h * 0.77f
    val laneSpread = h * 0.065f

    // 1. Sky gradient (shifts smoothly toward warm sunset in frenzy mode!)
    val frenzyMix = if (snapshot.frenzy) {
        ((GameConstants.FRENZY_THRESHOLD_SEC - snapshot.remainingSec) / 25f).coerceIn(0f, 1f)
    } else 0f

    val skyTop = lerp(Color(0xFF1D4ED8), Color(0xFF4C1D95), frenzyMix * 0.75f)
    val skyMid = lerp(Color(0xFF38BDF8), Color(0xFFEA580C), frenzyMix * 0.65f)
    val skyBot = lerp(Color(0xFFFEF3C7), Color(0xFFFDE047), frenzyMix * 0.5f)
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(skyTop, skyMid, skyBot),
            startY = 0f,
            endY = groundY
        ),
        size = Size(w, groundY + 4f)
    )

    // Sun / glowing orb
    val sunX = w * 0.5f
    val sunY = h * (0.24f + frenzyMix * 0.14f)
    val sunR = h * 0.13f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFFBEB).copy(alpha = 0.9f),
                Color(0xFFFDE68A).copy(alpha = 0.35f),
                Color.Transparent
            ),
            center = Offset(sunX, sunY),
            radius = sunR * 2.2f
        ),
        radius = sunR * 2.2f,
        center = Offset(sunX, sunY)
    )
    drawCircle(
        color = lerp(Color(0xFFFFFBEB), Color(0xFFFED7AA), frenzyMix),
        radius = sunR * 0.58f,
        center = Offset(sunX, sunY)
    )

    // Clouds drifting slowly
    drawCloud((timeSec * 14f + 80f) % (w + 180f) - 90f, h * 0.17f, h * 0.055f, Color.White.copy(alpha = 0.72f))
    drawCloud((timeSec * 9f + w * 0.45f) % (w + 220f) - 110f, h * 0.12f, h * 0.045f, Color.White.copy(alpha = 0.6f))
    drawCloud((timeSec * 12f + w * 0.8f) % (w + 200f) - 100f, h * 0.25f, h * 0.05f, Color.White.copy(alpha = 0.55f))

    // 2. Distant mountains
    val mtColor = lerp(Color(0xFF475569), Color(0xFF581C87), frenzyMix * 0.45f).copy(alpha = 0.55f)
    val mtPath = Path().apply {
        moveTo(0f, groundY)
        lineTo(w * 0.12f, groundY - h * 0.24f)
        lineTo(w * 0.26f, groundY - h * 0.08f)
        lineTo(w * 0.40f, groundY - h * 0.30f)
        lineTo(w * 0.54f, groundY - h * 0.10f)
        lineTo(w * 0.68f, groundY - h * 0.28f)
        lineTo(w * 0.84f, groundY - h * 0.12f)
        lineTo(w * 0.96f, groundY - h * 0.25f)
        lineTo(w, groundY - h * 0.16f)
        lineTo(w, groundY)
        close()
    }
    drawPath(mtPath, color = mtColor)

    // 3. Rolling hills
    val hillBack = Path().apply {
        moveTo(0f, groundY)
        quadraticTo(w * 0.22f, groundY - h * 0.16f, w * 0.48f, groundY - h * 0.05f)
        quadraticTo(w * 0.76f, groundY - h * 0.18f, w, groundY - h * 0.06f)
        lineTo(w, groundY)
        close()
    }
    drawPath(hillBack, color = lerp(Color(0xFF15803D), Color(0xFF3F6212), frenzyMix * 0.5f))

    val hillFront = Path().apply {
        moveTo(0f, groundY)
        quadraticTo(w * 0.30f, groundY - h * 0.09f, w * 0.60f, groundY - h * 0.02f)
        quadraticTo(w * 0.84f, groundY - h * 0.09f, w, groundY - h * 0.01f)
        lineTo(w, groundY)
        close()
    }
    drawPath(hillFront, color = lerp(Color(0xFF22C55E), Color(0xFF65A30D), frenzyMix * 0.45f))

    // 4. Ground & stone battlefield lane
    val roadTop = groundY - laneSpread * 0.95f
    val roadBottom = groundY + laneSpread * 1.45f
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFF16A34A), Color(0xFF14532D)),
            startY = roadTop - 16f,
            endY = h
        ),
        topLeft = Offset(0f, roadTop - 14f),
        size = Size(w, h - roadTop + 14f)
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFD6B98C), Color(0xFFB59260), Color(0xFF967346)),
            startY = roadTop,
            endY = roadBottom
        ),
        topLeft = Offset(0f, roadTop),
        size = Size(w, roadBottom - roadTop)
    )

    // Subtle cobblestone flecks
    for (i in 0 until 24) {
        val sx = ((i * 47 + 20) % 980) * scaleX
        val sy = roadTop + ((i * 29) % 100) / 100f * (roadBottom - roadTop)
        drawOval(
            color = Color(0xFF785A32).copy(alpha = 0.25f),
            topLeft = Offset(sx, sy),
            size = Size(10f * scaleX + 4f, 4f)
        )
    }

    // Center line marker
    val centerX = w * 0.5f
    drawLine(
        color = Color.White.copy(alpha = 0.28f),
        start = Offset(centerX, roadTop + 4f),
        end = Offset(centerX, roadBottom - 4f),
        strokeWidth = 3f
    )
    drawCircle(
        color = Color(0xFFFDE68A).copy(alpha = 0.35f),
        radius = laneSpread * 0.45f,
        center = Offset(centerX, (roadTop + roadBottom) * 0.5f),
        style = Stroke(width = 2.5f)
    )

    // 5. Castles (left blue, right red)
    val castleScale = (scaleX * 0.92f).coerceIn(0.65f, 1.55f)
    val leftShakeX = sin(timeSec * 65f) * leftHitShake * 8f * scaleX
    val rightShakeX = sin(timeSec * 65f) * rightHitShake * 8f * scaleX

    drawCastle(
        team = Team.LEFT,
        baseX = 56f * scaleX + leftShakeX,
        groundY = groundY + laneSpread * 0.35f,
        scale = castleScale,
        hpRatio = (snapshot.leftHp.toFloat() / GameConstants.CASTLE_MAX_HP).coerceIn(0f, 1f),
        isLocal = localTeam == Team.LEFT,
        hitFlash = leftHitShake,
        timeSec = timeSec
    )
    drawCastle(
        team = Team.RIGHT,
        baseX = (GameConstants.WORLD_WIDTH - 56f) * scaleX + rightShakeX,
        groundY = groundY + laneSpread * 0.35f,
        scale = castleScale,
        hpRatio = (snapshot.rightHp.toFloat() / GameConstants.CASTLE_MAX_HP).coerceIn(0f, 1f),
        isLocal = localTeam == Team.RIGHT,
        hitFlash = rightHitShake,
        timeSec = timeSec
    )

    // 6. Units sorted back-to-front by lane so overlapping looks natural
    val sortedUnits = snapshot.units.sortedBy { it.lane }
    for (unit in sortedUnits) {
        val ux = unitDisplayX(unit) * scaleX
        val uy = groundY + unit.lane * laneSpread
        val uScale = (scaleX * 0.95f).coerceIn(0.62f, 1.45f)
        drawUnit(unit, ux, uy, uScale, timeSec)
    }

    // 7. Projectiles (flying arrows with arc trajectory)
    for (p in snapshot.projectiles) {
        val t = p.progress.coerceIn(0f, 1f)
        val px = (p.startX + (p.targetX - p.startX) * t) * scaleX
        val basePy = groundY + p.lane * laneSpread - 28f * castleScale
        val dist = abs(p.targetX - p.startX)
        val arcHeight = (dist * 0.24f).coerceIn(22f, 75f) * castleScale
        val py = basePy - sin(t * PI.toFloat()) * arcHeight

        // Compute tangent angle for arrow orientation
        val dx = (p.targetX - p.startX) * scaleX
        val dy = -cos(t * PI.toFloat()) * arcHeight * PI.toFloat()
        val angleDeg = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()

        withTransform({
            translate(px, py)
            rotate(angleDeg, Offset.Zero)
        }) {
            val len = 18f * castleScale
            // Shaft
            drawLine(
                color = Color(0xFF78350F),
                start = Offset(-len * 0.6f, 0f),
                end = Offset(len * 0.4f, 0f),
                strokeWidth = 2.6f * castleScale,
                cap = StrokeCap.Round
            )
            // Arrowhead
            val head = Path().apply {
                moveTo(len * 0.6f, 0f)
                lineTo(len * 0.2f, -3.5f * castleScale)
                lineTo(len * 0.2f, 3.5f * castleScale)
                close()
            }
            drawPath(head, color = Color(0xFFE2E8F0))
            // Team fletching feather
            drawLine(
                color = TeamColors.light(p.team),
                start = Offset(-len * 0.65f, -2.8f * castleScale),
                end = Offset(-len * 0.35f, 0f),
                strokeWidth = 2f * castleScale
            )
            drawLine(
                color = TeamColors.light(p.team),
                start = Offset(-len * 0.65f, 2.8f * castleScale),
                end = Offset(-len * 0.35f, 0f),
                strokeWidth = 2f * castleScale
            )
        }
    }

    // 8. Particles
    for (pt in particles) {
        val alpha = (1f - pt.age / pt.duration).coerceIn(0f, 1f)
        drawCircle(
            color = Color(pt.colorArgb).copy(alpha = alpha),
            radius = pt.size * castleScale * (0.5f + 0.5f * alpha),
            center = Offset(pt.x * scaleX, groundY + pt.yOffset * castleScale)
        )
    }

    // 9. Floating damage numbers
    for (ft in floatingTexts) {
        val prog = (ft.age / ft.duration).coerceIn(0f, 1f)
        val alpha = (1f - prog * prog).coerceIn(0f, 1f)
        val fx = ft.x * scaleX
        val fy = groundY + ft.lane * laneSpread - (48f + prog * 38f) * castleScale
        drawTextCallback(ft.text, fx, fy, Color(ft.colorArgb), 18f * castleScale + 5f, alpha)
    }
}

private fun DrawScope.drawCloud(cx: Float, cy: Float, r: Float, color: Color) {
    drawCircle(color = color, radius = r, center = Offset(cx, cy))
    drawCircle(color = color, radius = r * 0.78f, center = Offset(cx - r * 0.9f, cy + r * 0.2f))
    drawCircle(color = color, radius = r * 0.82f, center = Offset(cx + r * 0.92f, cy + r * 0.16f))
    drawCircle(color = color, radius = r * 0.62f, center = Offset(cx + r * 1.55f, cy + r * 0.35f))
}

private fun DrawScope.drawCastle(
    team: Team,
    baseX: Float,
    groundY: Float,
    scale: Float,
    hpRatio: Float,
    isLocal: Boolean,
    hitFlash: Float,
    timeSec: Float
) {
    val dir = if (team == Team.LEFT) 1f else -1f
    val mainColor = TeamColors.main(team)
    val darkColor = TeamColors.dark(team)
    val lightColor = TeamColors.light(team)
    val wallColor = lerp(TeamColors.stoneLight, Color(0xFFFF7A7A), hitFlash * 0.65f)
    val wallShade = lerp(TeamColors.stoneMid, Color(0xFFDC2626), hitFlash * 0.45f)

    // Subtle ground glow highlighting the local player's castle
    if (isLocal) {
        drawOval(
            color = TeamColors.gold.copy(alpha = 0.28f + 0.1f * sin(timeSec * 4f)),
            topLeft = Offset(baseX - 64f * scale, groundY - 14f * scale),
            size = Size(128f * scale, 28f * scale)
        )
    }

    // Shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.25f),
        topLeft = Offset(baseX - 58f * scale, groundY - 6f * scale),
        size = Size(116f * scale, 18f * scale)
    )

    // Back tall keep
    val keepW = 54f * scale
    val keepH = 128f * scale
    val keepLeft = baseX - keepW / 2f - dir * 10f * scale
    drawRoundRect(
        color = wallShade,
        topLeft = Offset(keepLeft, groundY - keepH),
        size = Size(keepW, keepH),
        cornerRadius = CornerRadius(4f * scale)
    )

    // Keep pitched roof in team color
    val roofPath = Path().apply {
        moveTo(keepLeft - 6f * scale, groundY - keepH)
        lineTo(keepLeft + keepW / 2f, groundY - keepH - 36f * scale)
        lineTo(keepLeft + keepW + 6f * scale, groundY - keepH)
        close()
    }
    drawPath(roofPath, color = mainColor)
    val roofShade = Path().apply {
        moveTo(keepLeft + keepW / 2f, groundY - keepH - 36f * scale)
        lineTo(keepLeft + keepW + 6f * scale, groundY - keepH)
        lineTo(keepLeft + keepW / 2f, groundY - keepH)
        close()
    }
    drawPath(roofShade, color = darkColor.copy(alpha = 0.45f))

    // Main front fortress body
    val bodyW = 92f * scale
    val bodyH = 88f * scale
    val bodyLeft = baseX - bodyW / 2f
    drawRoundRect(
        color = wallColor,
        topLeft = Offset(bodyLeft, groundY - bodyH),
        size = Size(bodyW, bodyH),
        cornerRadius = CornerRadius(5f * scale)
    )

    // Subtle stone border shade on side
    drawRect(
        color = wallShade.copy(alpha = 0.65f),
        topLeft = Offset(if (team == Team.LEFT) bodyLeft else bodyLeft + bodyW - 14f * scale, groundY - bodyH),
        size = Size(14f * scale, bodyH)
    )

    // Horizontal stone bands
    for (row in 1..3) {
        val ly = groundY - row * 22f * scale
        drawLine(
            color = TeamColors.stoneDark.copy(alpha = 0.25f),
            start = Offset(bodyLeft + 4f * scale, ly),
            end = Offset(bodyLeft + bodyW - 4f * scale, ly),
            strokeWidth = 1.6f * scale
        )
    }

    // Battlements (crenelations)
    val merlonW = 14f * scale
    val merlonH = 14f * scale
    for (i in 0..3) {
        val mx = bodyLeft + i * 26f * scale
        drawRect(
            color = wallColor,
            topLeft = Offset(mx, groundY - bodyH - merlonH),
            size = Size(merlonW, merlonH)
        )
        drawRect(
            color = TeamColors.stoneDark.copy(alpha = 0.35f),
            topLeft = Offset(mx, groundY - bodyH - 2f * scale),
            size = Size(merlonW, 2.5f * scale)
        )
    }

    // Arched gate facing battlefield
    val gateW = 28f * scale
    val gateH = 38f * scale
    val gateX = if (team == Team.LEFT) bodyLeft + bodyW - gateW - 12f * scale else bodyLeft + 12f * scale
    val gatePath = Path().apply {
        moveTo(gateX, groundY)
        lineTo(gateX, groundY - gateH + 14f * scale)
        quadraticTo(gateX + gateW / 2f, groundY - gateH - 8f * scale, gateX + gateW, groundY - gateH + 14f * scale)
        lineTo(gateX + gateW, groundY)
        close()
    }
    drawPath(gatePath, color = Color(0xFF451A03))
    drawPath(gatePath, color = Color(0xFF78350F), style = Stroke(width = 3f * scale))

    // Iron portcullis bars
    for (b in 1..2) {
        val bx = gateX + gateW * (b / 3f)
        drawLine(
            color = Color(0xFF94A3B8).copy(alpha = 0.65f),
            start = Offset(bx, groundY - gateH + 12f * scale),
            end = Offset(bx, groundY - 4f * scale),
            strokeWidth = 1.6f * scale
        )
    }

    // Windows
    val winY = groundY - bodyH + 22f * scale
    val winX = if (team == Team.LEFT) bodyLeft + 22f * scale else bodyLeft + bodyW - 32f * scale
    drawRoundRect(
        color = Color(0xFF1E293B),
        topLeft = Offset(winX, winY),
        size = Size(10f * scale, 18f * scale),
        cornerRadius = CornerRadius(5f * scale)
    )
    // Shield emblem above gate
    val emblemCx = gateX + gateW / 2f
    val emblemCy = groundY - gateH - 16f * scale
    drawCircle(color = mainColor, radius = 9.5f * scale, center = Offset(emblemCx, emblemCy))
    drawCircle(color = TeamColors.gold, radius = 9.5f * scale, center = Offset(emblemCx, emblemCy), style = Stroke(width = 2f * scale))

    // Fluttering flag on top of keep
    val poleX = keepLeft + keepW / 2f
    val poleTop = groundY - keepH - 68f * scale
    drawLine(
        color = Color(0xFF334155),
        start = Offset(poleX, groundY - keepH - 34f * scale),
        end = Offset(poleX, poleTop),
        strokeWidth = 3f * scale,
        cap = StrokeCap.Round
    )
    val wave = sin(timeSec * 6.5f + (if (team == Team.LEFT) 0f else 1.5f)) * 5f * scale
    val flagPath = Path().apply {
        moveTo(poleX, poleTop)
        quadraticTo(poleX + dir * 20f * scale, poleTop + wave, poleX + dir * 38f * scale, poleTop + 5f * scale + wave * 0.7f)
        lineTo(poleX + dir * 30f * scale, poleTop + 12f * scale + wave * 0.5f)
        lineTo(poleX + dir * 38f * scale, poleTop + 19f * scale + wave * 0.7f)
        quadraticTo(poleX + dir * 20f * scale, poleTop + 16f * scale + wave, poleX, poleTop + 20f * scale)
        close()
    }
    drawPath(flagPath, color = mainColor)
    drawPath(flagPath, color = lightColor, style = Stroke(width = 1.3f * scale))
    drawCircle(color = TeamColors.gold, radius = 3.2f * scale, center = Offset(poleX, poleTop))

    // Damage cracks when castle HP drops
    if (hpRatio < 0.7f) {
        val crack = Path().apply {
            moveTo(bodyLeft + bodyW * 0.45f, groundY - bodyH + 10f * scale)
            lineTo(bodyLeft + bodyW * 0.52f, groundY - bodyH + 28f * scale)
            lineTo(bodyLeft + bodyW * 0.43f, groundY - bodyH + 42f * scale)
        }
        drawPath(crack, color = Color(0xFF292524).copy(alpha = 0.7f), style = Stroke(width = 2.2f * scale))
    }
    if (hpRatio < 0.35f) {
        // Rising smoke puffs
        for (s in 0..2) {
            val phase = (timeSec * 1.1f + s * 0.33f) % 1f
            val sx = bodyLeft + bodyW * (0.28f + s * 0.22f) + sin(timeSec * 2f + s) * 8f * scale
            val sy = groundY - bodyH - phase * 42f * scale
            drawCircle(
                color = Color(0xFF374151).copy(alpha = (1f - phase) * 0.55f),
                radius = (8f + phase * 14f) * scale,
                center = Offset(sx, sy)
            )
        }
    }
}

private fun DrawScope.drawUnit(
    unit: UnitSnapshot,
    x: Float,
    y: Float,
    scale: Float,
    timeSec: Float
) {
    val dir = if (unit.team == Team.LEFT) 1f else -1f
    val mainColor = TeamColors.main(unit.team)
    val darkColor = TeamColors.dark(unit.team)
    val lightColor = TeamColors.light(unit.team)
    val bob = if (unit.attacking) 0f else abs(sin(timeSec * 10f + unit.id)) * 3.5f * scale
    val swing = if (unit.attacking) {
        val ratio = (unit.attackTimer / unit.type.attackCooldown).coerceIn(0f, 1f)
        sin(ratio * PI.toFloat() * 1.6f)
    } else 0f

    // Ground shadow
    val shadowW = when (unit.type) {
        UnitType.GIANT -> 46f
        UnitType.KNIGHT -> 44f
        else -> 24f
    } * scale
    drawOval(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(x - shadowW / 2f, y - 4f * scale),
        size = Size(shadowW, 9f * scale)
    )

    withTransform({
        translate(x, y - bob)
        scale(dir, 1f, Offset.Zero)
    }) {
        when (unit.type) {
            UnitType.SWORDSMAN -> drawSwordsmanBody(scale, mainColor, darkColor, lightColor, timeSec + unit.id, unit.attacking, swing)
            UnitType.ARCHER -> drawArcherBody(scale, mainColor, darkColor, lightColor, timeSec + unit.id, unit.attacking, swing)
            UnitType.KNIGHT -> drawKnightBody(scale, mainColor, darkColor, lightColor, timeSec + unit.id, unit.attacking, swing)
            UnitType.GIANT -> drawGiantBody(scale, mainColor, darkColor, lightColor, timeSec + unit.id, unit.attacking, swing)
        }
    }

    // Mini health bar above damaged units (or always for Giant/Knight so tank status is clear)
    val hpRatio = (unit.hp.toFloat() / unit.maxHp).coerceIn(0f, 1f)
    if (hpRatio < 0.99f || unit.type == UnitType.GIANT || unit.type == UnitType.KNIGHT) {
        val barW = when (unit.type) {
            UnitType.GIANT -> 44f
            UnitType.KNIGHT -> 36f
            else -> 26f
        } * scale
        val barH = 4.5f * scale
        val barY = when (unit.type) {
            UnitType.GIANT -> y - 78f * scale
            UnitType.KNIGHT -> y - 58f * scale
            else -> y - 46f * scale
        }
        drawRoundRect(
            color = Color(0xFF0F172A).copy(alpha = 0.85f),
            topLeft = Offset(x - barW / 2f - 1f, barY - 1f),
            size = Size(barW + 2f, barH + 2f),
            cornerRadius = CornerRadius(3f)
        )
        drawRoundRect(
            color = if (unit.team == Team.LEFT) Color(0xFF38BDF8) else Color(0xFFF87171),
            topLeft = Offset(x - barW / 2f, barY),
            size = Size(barW * hpRatio, barH),
            cornerRadius = CornerRadius(2f)
        )
    }
}

private fun DrawScope.drawSwordsmanBody(
    s: Float,
    main: Color,
    dark: Color,
    light: Color,
    phase: Float,
    attacking: Boolean,
    swing: Float
) {
    val walk = if (attacking) 0f else sin(phase * 11f) * 5f * s
    // Legs
    drawLine(dark, Offset(-3f * s, -12f * s), Offset(-4f * s + walk, 0f), strokeWidth = 4f * s, cap = StrokeCap.Round)
    drawLine(dark, Offset(3f * s, -12f * s), Offset(4f * s - walk, 0f), strokeWidth = 4f * s, cap = StrokeCap.Round)
    // Tunic torso
    drawRoundRect(main, Offset(-7f * s, -27f * s), Size(14f * s, 16f * s), CornerRadius(4f * s))
    // Head
    drawCircle(Color(0xFFFDE68A), radius = 6.2f * s, center = Offset(0f, -32f * s))
    // Helmet + team plume
    drawArc(Color(0xFF94A3B8), startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(-7f * s, -39f * s), size = Size(14f * s, 12f * s))
    drawOval(light, topLeft = Offset(-5f * s, -43f * s), size = Size(8f * s, 5f * s))
    // Shield
    drawRoundRect(dark, Offset(-11f * s, -25f * s), Size(7f * s, 12f * s), CornerRadius(3f * s))
    drawRoundRect(TeamColors.gold, Offset(-11f * s, -25f * s), Size(7f * s, 12f * s), CornerRadius(3f * s), style = Stroke(width = 1.2f * s))
    // Swinging sword
    withTransform({
        translate(6f * s, -22f * s)
        rotate(-40f + swing * 110f, Offset.Zero)
    }) {
        drawLine(Color(0xFFE2E8F0), Offset(0f, 0f), Offset(18f * s, -10f * s), strokeWidth = 3.2f * s, cap = StrokeCap.Round)
        drawLine(TeamColors.gold, Offset(2f * s, -5f * s), Offset(7f * s, 3f * s), strokeWidth = 2.4f * s)
        if (attacking && swing > 0.45f) {
            drawArc(
                color = Color.White.copy(alpha = 0.7f),
                startAngle = -65f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = Offset(0f, -20f * s),
                size = Size(24f * s, 26f * s),
                style = Stroke(width = 3f * s, cap = StrokeCap.Round)
            )
        }
    }
}

private fun DrawScope.drawArcherBody(
    s: Float,
    main: Color,
    dark: Color,
    light: Color,
    phase: Float,
    attacking: Boolean,
    swing: Float
) {
    val walk = if (attacking) 0f else sin(phase * 10f) * 4.5f * s
    // Legs
    drawLine(Color(0xFF451A03), Offset(-3f * s, -12f * s), Offset(-4f * s + walk, 0f), strokeWidth = 3.6f * s, cap = StrokeCap.Round)
    drawLine(Color(0xFF451A03), Offset(3f * s, -12f * s), Offset(4f * s - walk, 0f), strokeWidth = 3.6f * s, cap = StrokeCap.Round)
    // Quiver
    drawRect(Color(0xFF78350F), topLeft = Offset(-10f * s, -30f * s), size = Size(5f * s, 14f * s))
    drawLine(light, Offset(-9f * s, -30f * s), Offset(-11f * s, -35f * s), strokeWidth = 1.6f * s)
    drawLine(light, Offset(-6f * s, -30f * s), Offset(-7f * s, -35f * s), strokeWidth = 1.6f * s)
    // Cloak/Body
    drawRoundRect(main, Offset(-6f * s, -27f * s), Size(12f * s, 16f * s), CornerRadius(4f * s))
    // Head + ranger hood
    drawCircle(Color(0xFFFDE68A), radius = 5.5f * s, center = Offset(1f * s, -32f * s))
    val hood = Path().apply {
        moveTo(-7f * s, -27f * s)
        lineTo(-5f * s, -39f * s)
        lineTo(7f * s, -36f * s)
        lineTo(-1f * s, -32f * s)
        close()
    }
    drawPath(hood, color = dark)
    // Wooden bow
    val bowX = 11f * s
    drawArc(
        color = Color(0xFF92400E),
        startAngle = -80f,
        sweepAngle = 160f,
        useCenter = false,
        topLeft = Offset(bowX - 7f * s, -34f * s),
        size = Size(12f * s, 22f * s),
        style = Stroke(width = 2.6f * s, cap = StrokeCap.Round)
    )
    // Bowstring pulling back
    val pull = if (attacking) swing * 5f * s else 0f
    drawLine(Color(0xFFE2E8F0), Offset(bowX - 2f * s, -33f * s), Offset(bowX - 2f * s - pull, -23f * s), strokeWidth = 1.2f * s)
    drawLine(Color(0xFFE2E8F0), Offset(bowX - 2f * s - pull, -23f * s), Offset(bowX - 2f * s, -13f * s), strokeWidth = 1.2f * s)
    if (attacking) {
        drawLine(Color(0xFFF8FAFC), Offset(bowX - 2f * s - pull, -23f * s), Offset(bowX + 10f * s, -23f * s), strokeWidth = 1.8f * s)
    }
}

private fun DrawScope.drawKnightBody(
    s: Float,
    main: Color,
    dark: Color,
    light: Color,
    phase: Float,
    attacking: Boolean,
    swing: Float
) {
    val gallop = if (attacking) 0f else sin(phase * 14f) * 6f * s
    // Horse legs
    val horseColor = Color(0xFF92400E)
    drawLine(horseColor, Offset(-11f * s, -13f * s), Offset(-14f * s - gallop, 0f), strokeWidth = 4.2f * s, cap = StrokeCap.Round)
    drawLine(horseColor, Offset(-6f * s, -13f * s), Offset(-7f * s + gallop, 0f), strokeWidth = 4.2f * s, cap = StrokeCap.Round)
    drawLine(horseColor, Offset(7f * s, -13f * s), Offset(8f * s - gallop, 0f), strokeWidth = 4.2f * s, cap = StrokeCap.Round)
    drawLine(horseColor, Offset(12f * s, -13f * s), Offset(15f * s + gallop, 0f), strokeWidth = 4.2f * s, cap = StrokeCap.Round)
    // Horse tail
    drawLine(Color(0xFF451A03), Offset(-15f * s, -22f * s), Offset(-22f * s, -14f * s), strokeWidth = 3.5f * s, cap = StrokeCap.Round)
    // Horse body + team blanket
    drawRoundRect(horseColor, Offset(-16f * s, -27f * s), Size(32f * s, 16f * s), CornerRadius(7f * s))
    drawRoundRect(main, Offset(-12f * s, -26f * s), Size(20f * s, 13f * s), CornerRadius(3f * s))
    drawLine(TeamColors.gold, Offset(-12f * s, -15f * s), Offset(8f * s, -15f * s), strokeWidth = 2f * s)
    // Horse neck & head
    val neck = Path().apply {
        moveTo(10f * s, -24f * s)
        lineTo(18f * s, -36f * s)
        lineTo(24f * s, -32f * s)
        lineTo(20f * s, -24f * s)
        close()
    }
    drawPath(neck, color = horseColor)
    // Armored rider
    drawRoundRect(Color(0xFFCBD5E1), Offset(-7f * s, -40f * s), Size(14f * s, 16f * s), CornerRadius(4f * s))
    drawRoundRect(dark, Offset(-5f * s, -38f * s), Size(10f * s, 12f * s), CornerRadius(2f * s))
    // Helmet + big team crest
    drawCircle(Color(0xFFE2E8F0), radius = 6.5f * s, center = Offset(0f, -45f * s))
    drawRect(Color(0xFF1E293B), topLeft = Offset(1f * s, -46f * s), size = Size(6f * s, 2.5f * s))
    drawOval(light, topLeft = Offset(-7f * s, -54f * s), size = Size(11f * s, 6f * s))
    // Charging lance
    withTransform({
        translate(2f * s, -32f * s)
        rotate(-8f + swing * 24f, Offset.Zero)
    }) {
        drawLine(Color(0xFFE2E8F0), Offset(-4f * s, 0f), Offset(32f * s, -4f * s), strokeWidth = 3.8f * s, cap = StrokeCap.Round)
        drawCircle(TeamColors.gold, radius = 4f * s, center = Offset(4f * s, 0f))
        val tip = Path().apply {
            moveTo(35f * s, -4.5f * s)
            lineTo(27f * s, -8f * s)
            lineTo(27f * s, -0.5f * s)
            close()
        }
        drawPath(tip, color = light)
    }
}

private fun DrawScope.drawGiantBody(
    s: Float,
    main: Color,
    dark: Color,
    light: Color,
    phase: Float,
    attacking: Boolean,
    swing: Float
) {
    val walk = if (attacking) 0f else sin(phase * 6.5f) * 5.5f * s
    // Massive legs
    drawLine(Color(0xFF57534E), Offset(-8f * s, -22f * s), Offset(-10f * s + walk, 0f), strokeWidth = 9.5f * s, cap = StrokeCap.Round)
    drawLine(Color(0xFF57534E), Offset(8f * s, -22f * s), Offset(10f * s - walk, 0f), strokeWidth = 9.5f * s, cap = StrokeCap.Round)
    // Broad chest & team sash
    drawRoundRect(Color(0xFFD6B59C), Offset(-17f * s, -54f * s), Size(34f * s, 35f * s), CornerRadius(9f * s))
    drawRoundRect(main, Offset(-17f * s, -32f * s), Size(34f * s, 14f * s), CornerRadius(3f * s))
    drawLine(TeamColors.gold, Offset(-17f * s, -31f * s), Offset(17f * s, -31f * s), strokeWidth = 2.6f * s)
    // Shoulder pauldrons
    drawCircle(dark, radius = 9.5f * s, center = Offset(-16f * s, -48f * s))
    drawCircle(dark, radius = 9.5f * s, center = Offset(16f * s, -48f * s))
    drawCircle(TeamColors.gold, radius = 9.5f * s, center = Offset(16f * s, -48f * s), style = Stroke(width = 1.8f * s))
    // Head + horned war helm
    drawCircle(Color(0xFFD6B59C), radius = 10f * s, center = Offset(0f, -62f * s))
    drawArc(dark, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(-11f * s, -73f * s), size = Size(22f * s, 18f * s))
    // Horns
    drawLine(Color(0xFFF8FAFC), Offset(-9f * s, -66f * s), Offset(-16f * s, -74f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
    drawLine(Color(0xFFF8FAFC), Offset(9f * s, -66f * s), Offset(16f * s, -74f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
    // Eyes
    drawCircle(light, radius = 1.8f * s, center = Offset(4f * s, -61f * s))
    // Huge wooden-iron club slamming
    withTransform({
        translate(15f * s, -45f * s)
        rotate(-55f + swing * 125f, Offset.Zero)
    }) {
        drawLine(Color(0xFF78350F), Offset(0f, 0f), Offset(28f * s, -18f * s), strokeWidth = 8f * s, cap = StrokeCap.Round)
        drawCircle(Color(0xFF475569), radius = 8.5f * s, center = Offset(28f * s, -18f * s))
        drawCircle(TeamColors.gold, radius = 2.5f * s, center = Offset(30f * s, -22f * s))
        drawCircle(TeamColors.gold, radius = 2.5f * s, center = Offset(33f * s, -15f * s))
    }
}

/**
 * Draws a clean mini emblem/silhouette for a unit card in the bottom HUD.
 */
fun DrawScope.drawUnitCardIcon(type: UnitType, team: Team) {
    val s = (size.minDimension / 54f).coerceIn(0.6f, 1.5f)
    val main = TeamColors.main(team)
    val dark = TeamColors.dark(team)
    val light = TeamColors.light(team)
    val baseY = when (type) {
        UnitType.GIANT -> size.height * 0.94f
        UnitType.KNIGHT -> size.height * 0.90f
        else -> size.height * 0.88f
    }
    val cx = size.width * 0.48f
    val iconScale = when (type) {
        UnitType.GIANT -> s * 0.62f
        UnitType.KNIGHT -> s * 0.72f
        else -> s * 0.92f
    }
    withTransform({
        translate(cx, baseY)
    }) {
        when (type) {
            UnitType.SWORDSMAN -> drawSwordsmanBody(iconScale, main, dark, light, 0f, false, 0f)
            UnitType.ARCHER -> drawArcherBody(iconScale, main, dark, light, 0f, false, 0f)
            UnitType.KNIGHT -> drawKnightBody(iconScale, main, dark, light, 0f, false, 0f)
            UnitType.GIANT -> drawGiantBody(iconScale, main, dark, light, 0f, false, 0f)
        }
    }
}
