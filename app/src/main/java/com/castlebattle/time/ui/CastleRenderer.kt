package com.castlebattle.time.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.castlebattle.time.game.Biomes
import com.castlebattle.time.game.EdgeDef
import com.castlebattle.time.game.Factions
import com.castlebattle.time.game.FxBurst
import com.castlebattle.time.game.GameNode
import com.castlebattle.time.game.GameSnapshot
import com.castlebattle.time.game.LaserBeam
import com.castlebattle.time.game.NodeType
import com.castlebattle.time.game.TroopGroup
import com.castlebattle.time.game.WORLD_HEIGHT
import com.castlebattle.time.game.WORLD_WIDTH
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

@Composable
fun BattlefieldCanvas(
    snapshot: GameSnapshot,
    fxBursts: List<FxBurst>,
    bgBitmap: Bitmap?,
    myPlayerId: Int,
    neighborLookup: (Int) -> Set<Int>,
    selectedNodeId: Int?,
    onSelectNode: (Int?) -> Unit,
    onSendTroops: (fromId: Int, toId: Int) -> Unit,
    onTapUpgrade: (nodeId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val biome = remember(snapshot.theme) { Biomes.styleFor(snapshot.theme) }
    val imageBitmap = remember(bgBitmap) { bgBitmap?.asImageBitmap() }

    var dragFromId by remember { mutableStateOf<Int?>(null) }
    var dragCurrentWorld by remember { mutableStateOf<Offset?>(null) }

    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
    }

    var lastScale by remember { mutableStateOf(1f) }
    var lastOffsetX by remember { mutableStateOf(0f) }
    var lastOffsetY by remember { mutableStateOf(0f) }

    fun toWorld(screen: Offset): Offset {
        return Offset(
            (screen.x - lastOffsetX) / lastScale,
            (screen.y - lastOffsetY) / lastScale
        )
    }

    fun hitNode(world: Offset, radius: Float = 52f): GameNode? {
        return snapshot.nodes.minByOrNull { hypot(it.x - world.x, it.y - world.y) }
            ?.takeIf { hypot(it.x - world.x, it.y - world.y) <= radius }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(snapshot.nodes, myPlayerId, selectedNodeId) {
                detectTapGestures { pos ->
                    val w = toWorld(pos)
                    val hit = hitNode(w)
                    if (hit == null) {
                        onSelectNode(null)
                    } else if (selectedNodeId != null && selectedNodeId != hit.id) {
                        val neighbors = neighborLookup(selectedNodeId)
                        if (neighbors.contains(hit.id)) {
                            onSendTroops(selectedNodeId, hit.id)
                            onSelectNode(null)
                        } else if (hit.owner == myPlayerId) {
                            onSelectNode(hit.id)
                        } else {
                            onSelectNode(null)
                        }
                    } else if (selectedNodeId == hit.id && hit.owner == myPlayerId) {
                        onTapUpgrade(hit.id)
                    } else if (hit.owner == myPlayerId) {
                        onSelectNode(hit.id)
                    }
                }
            }
            .pointerInput(snapshot.nodes, myPlayerId) {
                detectDragGestures(
                    onDragStart = { pos ->
                        val w = toWorld(pos)
                        val hit = hitNode(w, 58f)
                        if (hit != null && hit.owner == myPlayerId) {
                            dragFromId = hit.id
                            dragCurrentWorld = w
                            onSelectNode(hit.id)
                        }
                    },
                    onDrag = { change, _ ->
                        if (dragFromId != null) {
                            change.consume()
                            dragCurrentWorld = toWorld(change.position)
                        }
                    },
                    onDragEnd = {
                        val from = dragFromId
                        val endW = dragCurrentWorld
                        if (from != null && endW != null) {
                            val target = hitNode(endW, 64f)
                            if (target != null && target.id != from && neighborLookup(from).contains(target.id)) {
                                onSendTroops(from, target.id)
                            }
                        }
                        dragFromId = null
                        dragCurrentWorld = null
                        onSelectNode(null)
                    },
                    onDragCancel = {
                        dragFromId = null
                        dragCurrentWorld = null
                    }
                )
            }
    ) {
        val sx = size.width / WORLD_WIDTH
        val sy = size.height / WORLD_HEIGHT
        val scale = min(sx, sy)
        val ox = (size.width - WORLD_WIDTH * scale) * 0.5f
        val oy = (size.height - WORLD_HEIGHT * scale) * 0.5f
        lastScale = scale
        lastOffsetX = ox
        lastOffsetY = oy

        // 1. Background (Original JPEG image or biome gradient fallback)
        if (imageBitmap != null) {
            drawImage(
                image = imageBitmap,
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.toInt(), size.height.toInt())
            )
            // Subtle warm vignette for castle readability
            drawRect(Color(0x28120B07))
        } else {
            drawRect(
                brush = Brush.verticalGradient(listOf(biome.bgTop, biome.bgBottom))
            )
        }

        val nodeMap = snapshot.nodes.associateBy { it.id }

        // 2. Curved Bezier Roads
        for (edge in snapshot.edges) {
            val a = nodeMap[edge.a] ?: continue
            val b = nodeMap[edge.b] ?: continue
            drawBezierRoad(a, b, edge, biome.roadOuter, biome.roadFill, biome.roadRim, ox, oy, scale)
        }

        // 3. Valid target highlights when a node is selected or dragging
        val activeSrc = dragFromId ?: selectedNodeId
        val validTargets = if (activeSrc != null) neighborLookup(activeSrc) else emptySet()

        // 4. Drag arrow
        if (dragFromId != null && dragCurrentWorld != null) {
            val src = nodeMap[dragFromId!!]
            if (src != null) {
                val p1 = Offset(ox + src.x * scale, oy + src.y * scale)
                val p2 = Offset(ox + dragCurrentWorld!!.x * scale, oy + dragCurrentWorld!!.y * scale)
                drawLine(
                    color = Color(0x99F7D97E),
                    start = p1,
                    end = p2,
                    strokeWidth = 9f * scale,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f * scale, 12f * scale), 0f)
                )
                drawCircle(Color(0xFFF7D97E), radius = 10f * scale, center = p2)
            }
        }

        // 5. Marching troops
        for (tr in snapshot.troops) {
            drawTroopGroup(tr, ox, oy, scale, textPaint)
        }

        // 6. Laser beams from fortified towers
        for (beam in snapshot.lasers) {
            drawLaserBeam(beam, ox, oy, scale)
        }

        // 7. Castles
        val pulse = 0.5f + 0.5f * sin(snapshot.elapsed * 5.2f)
        for (node in snapshot.nodes) {
            val isSelected = node.id == activeSrc
            val isTarget = validTargets.contains(node.id)
            drawCastleNode(node, isSelected, isTarget, pulse, ox, oy, scale, textPaint)
        }

        // 8. Impact / capture bursts
        for (burst in fxBursts) {
            val p = (burst.life / burst.maxLife).coerceIn(0f, 1f)
            val cx = ox + burst.x * scale
            val cy = oy + burst.y * scale
            val r = burst.radius * (1.25f - p * 0.7f) * scale
            drawCircle(
                color = burst.color.copy(alpha = p * 0.75f),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = (5f * p + 1.5f) * scale)
            )
        }
    }
}

private fun DrawScope.drawBezierRoad(
    a: GameNode,
    b: GameNode,
    edge: EdgeDef,
    outerCol: Color,
    fillCol: Color,
    rimCol: Color,
    ox: Float,
    oy: Float,
    scale: Float
) {
    val path = Path().apply {
        moveTo(ox + a.x * scale, oy + a.y * scale)
        quadraticTo(
            ox + edge.cx * scale,
            oy + edge.cy * scale,
            ox + b.x * scale,
            oy + b.y * scale
        )
    }
    // Shadow/outer curb
    drawPath(
        path = path,
        color = outerCol.copy(alpha = 0.92f),
        style = Stroke(width = 34f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // Main cobblestone / dirt road bed
    drawPath(
        path = path,
        color = fillCol.copy(alpha = 0.94f),
        style = Stroke(width = 24f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // Subtle inner royal dashed centerline
    drawPath(
        path = path,
        color = rimCol.copy(alpha = 0.65f),
        style = Stroke(
            width = 3.2f * scale,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f * scale, 14f * scale), 0f)
        )
    )
}

private fun DrawScope.drawCastleNode(
    node: GameNode,
    isSelected: Boolean,
    isTarget: Boolean,
    pulse: Float,
    ox: Float,
    oy: Float,
    scale: Float,
    textPaint: Paint
) {
    val cx = ox + node.x * scale
    val cy = oy + node.y * scale
    val faction = Factions.get(node.owner)

    // Laser defense range indicator when selected
    if (isSelected && node.type.hasLaser) {
        val rng = (node.type.laserRange + (node.lvl - 1) * 20f) * scale
        drawCircle(
            color = faction.light.copy(alpha = 0.14f),
            radius = rng,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = faction.light.copy(alpha = 0.45f),
            radius = rng,
            center = Offset(cx, cy),
            style = Stroke(width = 2f * scale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * scale, 8f * scale)))
        )
    }

    // Selection / valid target rings
    if (isSelected) {
        drawCircle(
            color = Color(0xFFF7D97E).copy(alpha = 0.45f + pulse * 0.45f),
            radius = (48f + pulse * 4f) * scale,
            center = Offset(cx, cy),
            style = Stroke(width = 4.5f * scale)
        )
    } else if (isTarget) {
        drawCircle(
            color = Color(0xFF22C55E).copy(alpha = 0.42f + pulse * 0.35f),
            radius = (44f + pulse * 3f) * scale,
            center = Offset(cx, cy),
            style = Stroke(width = 3.5f * scale, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * scale, 8f * scale)))
        )
    }

    // Ground plaza & shadow
    drawOval(
        color = Color(0x70000000),
        topLeft = Offset(cx - 38f * scale, cy + 12f * scale),
        size = Size(76f * scale, 26f * scale)
    )
    drawCircle(
        color = Color(0xFF2B1C12),
        radius = 35f * scale,
        center = Offset(cx, cy + 2f * scale)
    )
    drawCircle(
        color = if (node.hitFlash > 0.2f) Color(0xFFFFD6D6) else faction.main,
        radius = 32f * scale,
        center = Offset(cx, cy + 2f * scale),
        style = Stroke(width = 4.5f * scale)
    )

    // Distinct silhouette by castle type
    val stoneBody = if (node.owner < 0) Color(0xFFB5B8BE) else Color(0xFFEDE2C8)
    val stoneDark = if (node.owner < 0) Color(0xFF6B7280) else Color(0xFF8C724A)

    when (node.type) {
        NodeType.CASTLE -> {
            // Central keep
            drawRoundRect(
                color = stoneBody,
                topLeft = Offset(cx - 20f * scale, cy - 22f * scale),
                size = Size(40f * scale, 36f * scale),
                cornerRadius = CornerRadius(4f * scale)
            )
            // Side towers
            for (dx in listOf(-24f, 12f)) {
                drawRect(
                    color = stoneDark,
                    topLeft = Offset(cx + dx * scale, cy - 28f * scale),
                    size = Size(12f * scale, 40f * scale)
                )
                drawRect(
                    color = faction.main,
                    topLeft = Offset(cx + (dx - 1f) * scale, cy - 33f * scale),
                    size = Size(14f * scale, 7f * scale)
                )
            }
            // Arched gate
            drawRoundRect(
                color = Color(0xFF1F130B),
                topLeft = Offset(cx - 7f * scale, cy - 2f * scale),
                size = Size(14f * scale, 16f * scale),
                cornerRadius = CornerRadius(7f * scale)
            )
        }

        NodeType.HORNED -> {
            // War citadel body
            drawRoundRect(
                color = stoneBody,
                topLeft = Offset(cx - 22f * scale, cy - 18f * scale),
                size = Size(44f * scale, 32f * scale),
                cornerRadius = CornerRadius(5f * scale)
            )
            // Giant ivory & bronze curving horns
            val leftHorn = Path().apply {
                moveTo(cx - 18f * scale, cy - 12f * scale)
                quadraticTo(cx - 38f * scale, cy - 28f * scale, cx - 22f * scale, cy - 42f * scale)
                lineTo(cx - 16f * scale, cy - 20f * scale)
                close()
            }
            val rightHorn = Path().apply {
                moveTo(cx + 18f * scale, cy - 12f * scale)
                quadraticTo(cx + 38f * scale, cy - 28f * scale, cx + 22f * scale, cy - 42f * scale)
                lineTo(cx + 16f * scale, cy - 20f * scale)
                close()
            }
            drawPath(leftHorn, color = Color(0xFFFBF2DC))
            drawPath(leftHorn, color = Color(0xFF8C6419), style = Stroke(width = 2.2f * scale))
            drawPath(rightHorn, color = Color(0xFFFBF2DC))
            drawPath(rightHorn, color = Color(0xFF8C6419), style = Stroke(width = 2.2f * scale))
            // Faction war shield emblem
            drawCircle(faction.main, radius = 9f * scale, center = Offset(cx, cy - 4f * scale))
            drawCircle(Color(0xFFF7D97E), radius = 9f * scale, center = Offset(cx, cy - 4f * scale), style = Stroke(2f * scale))
        }

        NodeType.SWIFT -> {
            // Tall sleek marble spire
            val spire = Path().apply {
                moveTo(cx, cy - 42f * scale)
                lineTo(cx + 18f * scale, cy - 6f * scale)
                lineTo(cx + 14f * scale, cy + 14f * scale)
                lineTo(cx - 14f * scale, cy + 14f * scale)
                lineTo(cx - 18f * scale, cy - 6f * scale)
                close()
            }
            drawPath(spire, color = Color(0xFFF4EFE2))
            drawPath(spire, color = faction.main, style = Stroke(width = 2.5f * scale))
            // Fluttering gilded pennant
            val flag = Path().apply {
                moveTo(cx, cy - 42f * scale)
                lineTo(cx + 22f * scale, cy - 35f * scale)
                lineTo(cx, cy - 28f * scale)
                close()
            }
            drawPath(flag, color = faction.main)
            drawPath(flag, color = Color(0xFFF7D97E), style = Stroke(1.5f * scale))
        }

        NodeType.FORTIFIED -> {
            // Armored octagon turret
            drawRoundRect(
                color = stoneDark,
                topLeft = Offset(cx - 22f * scale, cy - 22f * scale),
                size = Size(44f * scale, 36f * scale),
                cornerRadius = CornerRadius(10f * scale)
            )
            drawRoundRect(
                color = faction.main,
                topLeft = Offset(cx - 17f * scale, cy - 17f * scale),
                size = Size(34f * scale, 26f * scale),
                cornerRadius = CornerRadius(7f * scale),
                style = Stroke(width = 3f * scale)
            )
            // Glowing crystal laser lens on top
            drawCircle(
                color = faction.light.copy(alpha = 0.55f + pulse * 0.35f),
                radius = 12f * scale,
                center = Offset(cx, cy - 26f * scale)
            )
            drawCircle(
                color = Color(0xFFFFFFFF),
                radius = 5.5f * scale,
                center = Offset(cx, cy - 26f * scale)
            )
        }
    }

    // Level stars above castle
    if (node.lvl > 1) {
        textPaint.textSize = 15f * scale
        textPaint.color = android.graphics.Color.rgb(247, 217, 126)
        val stars = "★".repeat(node.lvl)
        drawContext.canvas.nativeCanvas.drawText(stars, cx, cy - 40f * scale, textPaint)
    }

    // Crisp troop count badge at base of castle
    val pillW = 46f * scale
    val pillH = 23f * scale
    drawRoundRect(
        color = Color(0xE8120B07),
        topLeft = Offset(cx - pillW * 0.5f, cy + 16f * scale),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(10f * scale)
    )
    drawRoundRect(
        color = faction.light,
        topLeft = Offset(cx - pillW * 0.5f, cy + 16f * scale),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(10f * scale),
        style = Stroke(width = 1.8f * scale)
    )
    textPaint.textSize = 15.5f * scale
    textPaint.color = android.graphics.Color.rgb(251, 242, 220)
    drawContext.canvas.nativeCanvas.drawText(
        node.troops.toInt().toString(),
        cx,
        cy + 33f * scale,
        textPaint
    )
}

private fun DrawScope.drawTroopGroup(
    tr: TroopGroup,
    ox: Float,
    oy: Float,
    scale: Float,
    textPaint: Paint
) {
    val faction = Factions.get(tr.owner)
    val cx = ox + tr.x * scale
    val cy = oy + tr.y * scale

    // Draw mini squad dots around center
    val dots = min(5, tr.count.coerceAtLeast(1))
    for (i in 0 until dots) {
        val ang = tr.angle + (i - dots * 0.5f) * 0.9f
        val r = if (i == 0) 0f else 11f * scale
        val dx = cx + cos(ang) * r
        val dy = cy + sin(ang) * r
        drawCircle(Color(0xAA000000), radius = 6.5f * scale, center = Offset(dx, dy + 2f * scale))
        drawCircle(faction.main, radius = 6.0f * scale, center = Offset(dx, dy))
        drawCircle(Color(0xFFFBF2DC), radius = 2.6f * scale, center = Offset(dx, dy - 1f * scale))
    }

    // Count label pill
    drawRoundRect(
        color = Color(0xDD120B07),
        topLeft = Offset(cx - 15f * scale, cy - 26f * scale),
        size = Size(30f * scale, 16f * scale),
        cornerRadius = CornerRadius(8f * scale)
    )
    textPaint.textSize = 12f * scale
    textPaint.color = android.graphics.Color.rgb(247, 217, 126)
    drawContext.canvas.nativeCanvas.drawText(
        tr.count.toString(),
        cx,
        cy - 14f * scale,
        textPaint
    )
}

private fun DrawScope.drawLaserBeam(
    beam: LaserBeam,
    ox: Float,
    oy: Float,
    scale: Float
) {
    val faction = Factions.get(beam.owner)
    val start = Offset(ox + beam.fromX * scale, oy + beam.fromY * scale)
    val end = Offset(ox + beam.toX * scale, oy + beam.toY * scale)
    drawLine(
        color = faction.light.copy(alpha = 0.55f),
        start = start,
        end = end,
        strokeWidth = 9f * scale,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color.White,
        start = start,
        end = end,
        strokeWidth = 3f * scale,
        cap = StrokeCap.Round
    )
}
