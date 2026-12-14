package com.example.myapplication.game

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.min
import kotlin.math.sin

internal data class RoadGeometry(
    val roadLeft: Float,
    val roadWidth: Float,
    val roadRight: Float,
    val laneWidth: Float,
    val kerbWidth: Float
) {
    fun laneCenterX(lanePos: Float): Float = roadLeft + laneWidth * (lanePos + 0.5f)
}

internal fun computeRoadGeometry(canvasSize: Size, laneCount: Int): RoadGeometry {
    val roadWidth = min(canvasSize.width * 0.78f, canvasSize.height * 0.58f)
    val roadLeft = (canvasSize.width - roadWidth) / 2f
    val kerbWidth = (roadWidth * 0.032f).coerceIn(6f, 16f)
    return RoadGeometry(
        roadLeft = roadLeft,
        roadWidth = roadWidth,
        roadRight = roadLeft + roadWidth,
        laneWidth = roadWidth / laneCount,
        kerbWidth = kerbWidth
    )
}

internal fun DrawScope.drawDrivingWorld(engine: DrivingGameEngine) {
    val geo = computeRoadGeometry(size, engine.laneCount)

    // Screen shake offset on crash or shield break
    val shakeIntensity = engine.screenShakeRemaining * 28f
    val shakeX = if (shakeIntensity > 0.1f) sin(engine.screenShakeRemaining * 95f) * shakeIntensity else 0f
    val shakeY = if (shakeIntensity > 0.1f) sin(engine.screenShakeRemaining * 120f + 1.3f) * shakeIntensity * 0.6f else 0f

    translate(left = shakeX, top = shakeY) {
        drawGrassAndRoad(geo, engine)
        drawRoadsideProps(geo, engine.roadsideProps)
        drawPickups(geo, engine.pickups, engine.elapsedSeconds)
        drawTrafficCars(geo, engine.trafficCars)
        drawParticles(geo, engine.particles)
        drawPlayerCar(geo, engine)

        if (engine.nitroSecondsLeft > 0f) {
            drawNitroSpeedLines(engine.roadScrollOffset)
        }
    }
}

private fun DrawScope.drawGrassAndRoad(geo: RoadGeometry, engine: DrivingGameEngine) {
    // Base grass
    drawRect(color = Color(0xFF2E7D32), size = size)

    // Scrolling subtle grass stripes for strong sense of speed
    val stripeHeight = size.height / 7f
    val stripeOffset = (engine.roadScrollOffset * stripeHeight * 2f) % (stripeHeight * 2f)
    var y = -stripeHeight * 2f + stripeOffset
    while (y < size.height + stripeHeight) {
        drawRect(
            color = Color(0xFF388E3C),
            topLeft = Offset(0f, y),
            size = Size(size.width, stripeHeight)
        )
        y += stripeHeight * 2f
    }

    // Road shoulder shadow
    drawRect(
        color = Color(0xFF1B2327),
        topLeft = Offset(geo.roadLeft - geo.kerbWidth - 4f, 0f),
        size = Size(geo.roadWidth + (geo.kerbWidth + 4f) * 2f, size.height)
    )

    // Scrolling red & white racing kerbs
    val kerbSegmentHeight = size.height / 16f
    val kerbOffset = (engine.roadScrollOffset * kerbSegmentHeight * 2f) % (kerbSegmentHeight * 2f)
    var ky = -kerbSegmentHeight * 2f + kerbOffset
    var isRed = true
    while (ky < size.height + kerbSegmentHeight) {
        val kerbColor = if (isRed) Color(0xFFE53935) else Color(0xFFF5F5F5)
        drawRect(
            color = kerbColor,
            topLeft = Offset(geo.roadLeft - geo.kerbWidth, ky),
            size = Size(geo.kerbWidth, kerbSegmentHeight)
        )
        drawRect(
            color = kerbColor,
            topLeft = Offset(geo.roadRight, ky),
            size = Size(geo.kerbWidth, kerbSegmentHeight)
        )
        ky += kerbSegmentHeight
        isRed = !isRed
    }

    // Asphalt road surface
    drawRect(
        color = Color(0xFF2B343B),
        topLeft = Offset(geo.roadLeft, 0f),
        size = Size(geo.roadWidth, size.height)
    )

    // Subtle alternating lane shading
    for (lane in 0 until engine.laneCount) {
        if (lane % 2 == 1) {
            drawRect(
                color = Color(0xFF262F36),
                topLeft = Offset(geo.roadLeft + lane * geo.laneWidth, 0f),
                size = Size(geo.laneWidth, size.height)
            )
        }
    }

    // Solid white outer lane boundary lines
    val edgeLineWidth = 4f
    drawRect(
        color = Color(0xCCFFFFFF),
        topLeft = Offset(geo.roadLeft + 4f, 0f),
        size = Size(edgeLineWidth, size.height)
    )
    drawRect(
        color = Color(0xCCFFFFFF),
        topLeft = Offset(geo.roadRight - edgeLineWidth - 4f, 0f),
        size = Size(edgeLineWidth, size.height)
    )

    // Scrolling dashed lane dividers
    val dashPeriod = size.height / 8f
    val dashLength = dashPeriod * 0.48f
    val dashOffset = (engine.roadScrollOffset * dashPeriod) % dashPeriod
    for (divider in 1 until engine.laneCount) {
        val x = geo.roadLeft + divider * geo.laneWidth
        var dy = -dashPeriod + dashOffset
        while (dy < size.height + dashPeriod) {
            drawLine(
                color = Color(0xB3ECEFF1),
                start = Offset(x, dy),
                end = Offset(x, dy + dashLength),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
            dy += dashPeriod
        }
    }
}

private fun DrawScope.drawRoadsideProps(geo: RoadGeometry, props: List<RoadsideProp>) {
    val leftVergeWidth = (geo.roadLeft - geo.kerbWidth).coerceAtLeast(0f)
    val rightVergeStart = geo.roadRight + geo.kerbWidth
    val rightVergeWidth = (size.width - rightVergeStart).coerceAtLeast(0f)
    if (leftVergeWidth < 18f) return

    for (prop in props) {
        val cx = if (prop.isLeft) {
            leftVergeWidth * (1f - prop.offsetRatio)
        } else {
            rightVergeStart + rightVergeWidth * prop.offsetRatio
        }
        val cy = prop.y * size.height

        when (prop.kind) {
            PropKind.TREE -> {
                val r = (leftVergeWidth * 0.28f).coerceIn(10f, 24f)
                drawCircle(
                    color = Color(0x33000000),
                    radius = r,
                    center = Offset(cx + 4f, cy + 5f)
                )
                drawCircle(
                    color = Color(0xFF1B5E20),
                    radius = r,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFF43A047),
                    radius = r * 0.72f,
                    center = Offset(cx - r * 0.16f, cy - r * 0.16f)
                )
            }
            PropKind.BUSH -> {
                val r = (leftVergeWidth * 0.18f).coerceIn(7f, 16f)
                drawCircle(
                    color = Color(0xFF2E7D32),
                    radius = r,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFF66BB6A),
                    radius = r * 0.65f,
                    center = Offset(cx - 2f, cy - 2f)
                )
            }
            PropKind.LAMP -> {
                val lampX = if (prop.isLeft) geo.roadLeft - geo.kerbWidth - 8f else geo.roadRight + geo.kerbWidth + 8f
                val armEndX = if (prop.isLeft) geo.roadLeft + 8f else geo.roadRight - 8f
                drawLine(
                    color = Color(0xFF90A4AE),
                    start = Offset(lampX, cy),
                    end = Offset(armEndX, cy),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = Color(0x44FFF59D),
                    radius = 16f,
                    center = Offset(armEndX, cy)
                )
                drawCircle(
                    color = Color(0xFFFFF176),
                    radius = 5f,
                    center = Offset(armEndX, cy)
                )
            }
        }
    }
}

private fun DrawScope.drawPickups(
    geo: RoadGeometry,
    pickups: List<PickupItem>,
    elapsedSeconds: Float
) {
    val pulse = 1f + sin(elapsedSeconds * 7f) * 0.08f
    for (item in pickups) {
        val cx = geo.laneCenterX(item.lane.toFloat())
        val cy = item.y * size.height
        val baseRadius = (geo.laneWidth * 0.21f).coerceIn(12f, 24f)

        when (item.type) {
            PickupType.COIN -> {
                val r = baseRadius * pulse
                drawCircle(
                    color = Color(0x44FFD54F),
                    radius = r * 1.45f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFFFFB300),
                    radius = r,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFFFFE082),
                    radius = r * 0.72f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFFFFB300),
                    radius = r * 0.35f,
                    center = Offset(cx, cy)
                )
            }
            PickupType.SHIELD -> {
                val r = baseRadius * 1.15f * pulse
                drawCircle(
                    color = Color(0x4400E5FF),
                    radius = r * 1.5f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFF00ACC1),
                    radius = r,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFFE0F7FA),
                    radius = r * 0.65f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3.5f)
                )
                drawCircle(
                    color = Color(0xFFFFFFFF),
                    radius = r * 0.22f,
                    center = Offset(cx, cy)
                )
            }
            PickupType.NITRO -> {
                val r = baseRadius * 1.15f * pulse
                drawCircle(
                    color = Color(0x44FF6D00),
                    radius = r * 1.55f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFFFF5722),
                    radius = r,
                    center = Offset(cx, cy)
                )
                // Lightning bolt icon inside nitro orb
                val bolt = Path().apply {
                    moveTo(cx + r * 0.1f, cy - r * 0.58f)
                    lineTo(cx - r * 0.35f, cy + r * 0.05f)
                    lineTo(cx + r * 0.02f, cy + r * 0.05f)
                    lineTo(cx - r * 0.12f, cy + r * 0.58f)
                    lineTo(cx + r * 0.38f, cy - r * 0.08f)
                    lineTo(cx + r * 0.02f, cy - r * 0.08f)
                    close()
                }
                drawPath(path = bolt, color = Color(0xFFFFEB3B))
            }
        }
    }
}

private fun DrawScope.drawTrafficCars(geo: RoadGeometry, trafficCars: List<TrafficCar>) {
    for (car in trafficCars) {
        val cx = geo.laneCenterX(car.lane.toFloat())
        val cy = car.y * size.height
        val carW = geo.laneWidth * car.type.widthFactor
        val carH = size.height * car.type.heightNormalized

        if (car.type == TrafficType.TRUCK) {
            drawTruck(cx, cy, carW, carH, car.type.bodyColor, car.type.accentColor)
        } else {
            drawStandardCar(
                cx = cx,
                cy = cy,
                width = carW,
                height = carH,
                bodyColor = car.type.bodyColor,
                accentColor = car.type.accentColor,
                isTaxi = car.type == TrafficType.TAXI,
                stripeColor = null,
                alpha = 1f
            )
        }
    }
}

private fun DrawScope.drawPlayerCar(geo: RoadGeometry, engine: DrivingGameEngine) {
    val cx = geo.laneCenterX(engine.playerLanePos)
    val cy = engine.playerY * size.height
    val carW = geo.laneWidth * engine.playerWidthFactor
    val carH = size.height * engine.playerHeightNormalized

    // Blink softly during post-shield invulnerability
    val alpha = if (engine.invulnerableRemaining > 0f) {
        val blink = sin(engine.invulnerableRemaining * 32f)
        if (blink > 0f) 0.95f else 0.45f
    } else {
        1f
    }

    val skin = engine.currentSkin

    rotate(degrees = engine.playerTiltDeg, pivot = Offset(cx, cy)) {
        // Headlight beams ahead of the player car
        val beamHeight = carH * 1.15f
        val leftBeam = Path().apply {
            moveTo(cx - carW * 0.32f, cy - carH * 0.46f)
            lineTo(cx - carW * 0.72f, cy - carH * 0.46f - beamHeight)
            lineTo(cx - carW * 0.02f, cy - carH * 0.46f - beamHeight)
            close()
        }
        val rightBeam = Path().apply {
            moveTo(cx + carW * 0.32f, cy - carH * 0.46f)
            lineTo(cx + carW * 0.02f, cy - carH * 0.46f - beamHeight)
            lineTo(cx + carW * 0.72f, cy - carH * 0.46f - beamHeight)
            close()
        }
        val beamBrush = Brush.verticalGradient(
            colors = listOf(Color(0x00FFFDE7), Color(0x36FFF9C4)),
            startY = cy - carH * 0.46f - beamHeight,
            endY = cy - carH * 0.46f
        )
        drawPath(path = leftBeam, brush = beamBrush)
        drawPath(path = rightBeam, brush = beamBrush)

        // Nitro twin exhaust glow
        if (engine.nitroSecondsLeft > 0f) {
            val flameLen = carH * (0.42f + 0.14f * sin(engine.nitroPulsePhase))
            val flameBrush = Brush.verticalGradient(
                colors = listOf(Color(0xFF00E5FF), Color(0xFFFFAB40), Color(0x00FF5722)),
                startY = cy + carH * 0.45f,
                endY = cy + carH * 0.45f + flameLen
            )
            drawRoundRect(
                brush = flameBrush,
                topLeft = Offset(cx - carW * 0.28f, cy + carH * 0.44f),
                size = Size(carW * 0.18f, flameLen),
                cornerRadius = CornerRadius(12f, 12f)
            )
            drawRoundRect(
                brush = flameBrush,
                topLeft = Offset(cx + carW * 0.10f, cy + carH * 0.44f),
                size = Size(carW * 0.18f, flameLen),
                cornerRadius = CornerRadius(12f, 12f)
            )
        }

        drawStandardCar(
            cx = cx,
            cy = cy,
            width = carW,
            height = carH,
            bodyColor = skin.bodyColor,
            accentColor = skin.accentColor,
            isTaxi = false,
            stripeColor = skin.stripeColor,
            alpha = alpha,
            hasSpoiler = true
        )

        // Shield energy bubble
        if (engine.hasShield) {
            val shieldPulse = 1f + sin(engine.elapsedSeconds * 8f) * 0.05f
            val shieldRadius = (carH * 0.65f) * shieldPulse
            drawCircle(
                color = Color(0x2E00E5FF),
                radius = shieldRadius,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color(0xCC40C4FF),
                radius = shieldRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 4f)
            )
        }
    }
}

private fun DrawScope.drawStandardCar(
    cx: Float,
    cy: Float,
    width: Float,
    height: Float,
    bodyColor: Color,
    accentColor: Color,
    isTaxi: Boolean,
    stripeColor: Color?,
    alpha: Float,
    hasSpoiler: Boolean = false
) {
    val left = cx - width / 2f
    val top = cy - height / 2f
    val bodyCorner = CornerRadius(width * 0.28f, width * 0.28f)

    // Ground drop shadow
    drawRoundRect(
        color = Color(0x55000000),
        topLeft = Offset(left + 5f, top + 7f),
        size = Size(width, height),
        cornerRadius = bodyCorner
    )

    // Four tires peeking slightly outside the chassis
    val wheelW = width * 0.16f
    val wheelH = height * 0.20f
    val wheelColor = Color(0xFF15191C).copy(alpha = alpha)
    drawRoundRect(wheelColor, Offset(left - wheelW * 0.35f, top + height * 0.14f), Size(wheelW, wheelH), CornerRadius(4f, 4f))
    drawRoundRect(wheelColor, Offset(left + width - wheelW * 0.65f, top + height * 0.14f), Size(wheelW, wheelH), CornerRadius(4f, 4f))
    drawRoundRect(wheelColor, Offset(left - wheelW * 0.35f, top + height * 0.66f), Size(wheelW, wheelH), CornerRadius(4f, 4f))
    drawRoundRect(wheelColor, Offset(left + width - wheelW * 0.65f, top + height * 0.66f), Size(wheelW, wheelH), CornerRadius(4f, 4f))

    // Main car body
    drawRoundRect(
        color = bodyColor.copy(alpha = alpha),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = bodyCorner
    )

    // Optional racing stripes on player car
    if (stripeColor != null) {
        val stripeW = width * 0.11f
        val gap = width * 0.06f
        drawRect(
            color = stripeColor.copy(alpha = alpha * 0.9f),
            topLeft = Offset(cx - gap / 2f - stripeW, top + height * 0.03f),
            size = Size(stripeW, height * 0.94f)
        )
        drawRect(
            color = stripeColor.copy(alpha = alpha * 0.9f),
            topLeft = Offset(cx + gap / 2f, top + height * 0.03f),
            size = Size(stripeW, height * 0.94f)
        )
    }

    // Cabin / roof
    val cabinW = width * 0.72f
    val cabinH = height * 0.48f
    val cabinLeft = cx - cabinW / 2f
    val cabinTop = top + height * 0.27f
    drawRoundRect(
        color = accentColor.copy(alpha = alpha),
        topLeft = Offset(cabinLeft, cabinTop),
        size = Size(cabinW, cabinH),
        cornerRadius = CornerRadius(width * 0.16f, width * 0.16f)
    )

    // Front windshield
    drawRoundRect(
        color = Color(0xFF1E293B).copy(alpha = alpha),
        topLeft = Offset(cabinLeft + cabinW * 0.06f, top + height * 0.22f),
        size = Size(cabinW * 0.88f, height * 0.17f),
        cornerRadius = CornerRadius(width * 0.12f, width * 0.12f)
    )

    // Rear window
    drawRoundRect(
        color = Color(0xFF1E293B).copy(alpha = alpha),
        topLeft = Offset(cabinLeft + cabinW * 0.10f, top + height * 0.63f),
        size = Size(cabinW * 0.80f, height * 0.12f),
        cornerRadius = CornerRadius(width * 0.10f, width * 0.10f)
    )

    // Taxi roof sign
    if (isTaxi) {
        drawRoundRect(
            color = Color(0xFF212121),
            topLeft = Offset(cx - width * 0.18f, cy - height * 0.04f),
            size = Size(width * 0.36f, height * 0.09f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawRoundRect(
            color = Color(0xFFFFF59D),
            topLeft = Offset(cx - width * 0.14f, cy - height * 0.025f),
            size = Size(width * 0.28f, height * 0.06f),
            cornerRadius = CornerRadius(3f, 3f)
        )
    }

    // Rear racing spoiler
    if (hasSpoiler) {
        drawRoundRect(
            color = Color(0xFF1A1A1A).copy(alpha = alpha),
            topLeft = Offset(left + width * 0.06f, top + height * 0.87f),
            size = Size(width * 0.88f, height * 0.07f),
            cornerRadius = CornerRadius(4f, 4f)
        )
    }

    // Headlights (front)
    val lightW = width * 0.20f
    val lightH = height * 0.055f
    drawRoundRect(
        color = Color(0xFFFFF59D).copy(alpha = alpha),
        topLeft = Offset(left + width * 0.12f, top + height * 0.02f),
        size = Size(lightW, lightH),
        cornerRadius = CornerRadius(4f, 4f)
    )
    drawRoundRect(
        color = Color(0xFFFFF59D).copy(alpha = alpha),
        topLeft = Offset(left + width * 0.68f, top + height * 0.02f),
        size = Size(lightW, lightH),
        cornerRadius = CornerRadius(4f, 4f)
    )

    // Taillights (back)
    drawRoundRect(
        color = Color(0xFFFF1744).copy(alpha = alpha),
        topLeft = Offset(left + width * 0.12f, top + height * 0.93f),
        size = Size(lightW, lightH * 0.85f),
        cornerRadius = CornerRadius(3f, 3f)
    )
    drawRoundRect(
        color = Color(0xFFFF1744).copy(alpha = alpha),
        topLeft = Offset(left + width * 0.68f, top + height * 0.93f),
        size = Size(lightW, lightH * 0.85f),
        cornerRadius = CornerRadius(3f, 3f)
    )
}

private fun DrawScope.drawTruck(
    cx: Float,
    cy: Float,
    width: Float,
    height: Float,
    cabColor: Color,
    trailerColor: Color
) {
    val left = cx - width / 2f
    val top = cy - height / 2f

    // Shadow
    drawRoundRect(
        color = Color(0x55000000),
        topLeft = Offset(left + 6f, top + 8f),
        size = Size(width, height),
        cornerRadius = CornerRadius(10f, 10f)
    )

    // Front cab
    val cabH = height * 0.28f
    drawRoundRect(
        color = cabColor,
        topLeft = Offset(left + width * 0.06f, top),
        size = Size(width * 0.88f, cabH),
        cornerRadius = CornerRadius(10f, 10f)
    )
    // Cab windshield
    drawRoundRect(
        color = Color(0xFF263238),
        topLeft = Offset(left + width * 0.14f, top + cabH * 0.18f),
        size = Size(width * 0.72f, cabH * 0.42f),
        cornerRadius = CornerRadius(6f, 6f)
    )

    // Cargo trailer
    val trailerTop = top + cabH + height * 0.03f
    val trailerH = height - cabH - height * 0.03f
    drawRoundRect(
        color = trailerColor,
        topLeft = Offset(left, trailerTop),
        size = Size(width, trailerH),
        cornerRadius = CornerRadius(8f, 8f)
    )
    // Subtle ribs on truck roof
    for (i in 1..3) {
        val ry = trailerTop + trailerH * (i * 0.24f)
        drawLine(
            color = Color(0xFFCFD8DC),
            start = Offset(left + width * 0.08f, ry),
            end = Offset(left + width * 0.92f, ry),
            strokeWidth = 3f
        )
    }

    // Rear taillights
    val lightW = width * 0.22f
    drawRect(
        color = Color(0xFFFF1744),
        topLeft = Offset(left + width * 0.08f, top + height - 7f),
        size = Size(lightW, 6f)
    )
    drawRect(
        color = Color(0xFFFF1744),
        topLeft = Offset(left + width * 0.70f, top + height - 7f),
        size = Size(lightW, 6f)
    )
}

private fun DrawScope.drawParticles(geo: RoadGeometry, particles: List<SparkParticle>) {
    for (p in particles) {
        val alpha = (p.life / p.maxLife).coerceIn(0f, 1f)
        val px = geo.laneCenterX(p.x)
        val py = p.y * size.height
        drawCircle(
            color = p.color.copy(alpha = alpha),
            radius = p.radius * (0.4f + 0.6f * alpha),
            center = Offset(px, py)
        )
    }
}

private fun DrawScope.drawNitroSpeedLines(scrollOffset: Float) {
    val lineCount = 8
    val step = size.height / lineCount
    val offset = (scrollOffset * step * 3f) % step
    for (i in 0..lineCount) {
        val y = i * step + offset - step
        val leftX = (i % 3) * 14f + 10f
        val rightX = size.width - leftX
        drawLine(
            color = Color(0x66FFFFFF),
            start = Offset(leftX, y),
            end = Offset(leftX, y + 68f),
            strokeWidth = 3f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0x66FFFFFF),
            start = Offset(rightX, y + 25f),
            end = Offset(rightX, y + 93f),
            strokeWidth = 3f,
            cap = StrokeCap.Round
        )
    }
}
