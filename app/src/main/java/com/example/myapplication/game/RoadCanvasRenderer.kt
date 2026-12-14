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

private data class WeatherPalette(
    val grassBase: Color,
    val grassStripe: Color,
    val roadBase: Color,
    val roadAltLane: Color,
    val kerbAccent: Color,
    val kerbLight: Color,
    val edgeLine: Color,
    val dashLine: Color,
    val treeOuter: Color,
    val treeInner: Color,
    val lampHalo: Color,
    val headlightIntensity: Float,
    val ambientOverlay: Color
)

private fun paletteFor(weather: WeatherMode): WeatherPalette = when (weather) {
    WeatherMode.DAY -> WeatherPalette(
        grassBase = Color(0xFF2E7D32),
        grassStripe = Color(0xFF388E3C),
        roadBase = Color(0xFF2B343B),
        roadAltLane = Color(0xFF262F36),
        kerbAccent = Color(0xFFE53935),
        kerbLight = Color(0xFFF5F5F5),
        edgeLine = Color(0xCCFFFFFF),
        dashLine = Color(0xB3ECEFF1),
        treeOuter = Color(0xFF1B5E20),
        treeInner = Color(0xFF43A047),
        lampHalo = Color(0x38FFF59D),
        headlightIntensity = 0.24f,
        ambientOverlay = Color.Transparent
    )
    WeatherMode.NIGHT -> WeatherPalette(
        grassBase = Color(0xFF0B1924),
        grassStripe = Color(0xFF0F2230),
        roadBase = Color(0xFF141B24),
        roadAltLane = Color(0xFF10161E),
        kerbAccent = Color(0xFF00B8D4),
        kerbLight = Color(0xFF37474F),
        edgeLine = Color(0xCC00E5FF),
        dashLine = Color(0x9980D8FF),
        treeOuter = Color(0xFF0A2420),
        treeInner = Color(0xFF123A32),
        lampHalo = Color(0x70FFE082),
        headlightIntensity = 0.54f,
        ambientOverlay = Color(0x28040B1A)
    )
    WeatherMode.RAIN -> WeatherPalette(
        grassBase = Color(0xFF1C3A33),
        grassStripe = Color(0xFF22463E),
        roadBase = Color(0xFF1F2B35),
        roadAltLane = Color(0xFF1A252E),
        kerbAccent = Color(0xFFC62828),
        kerbLight = Color(0xFFB0BEC5),
        edgeLine = Color(0xAACFD8DC),
        dashLine = Color(0x99B0BEC5),
        treeOuter = Color(0xFF12312B),
        treeInner = Color(0xFF214E43),
        lampHalo = Color(0x55FFF59D),
        headlightIntensity = 0.42f,
        ambientOverlay = Color(0x2A0F2030)
    )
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
    val palette = paletteFor(engine.activeWeather)

    val shakeIntensity = engine.screenShakeRemaining * 28f
    val shakeX = if (shakeIntensity > 0.1f) sin(engine.screenShakeRemaining * 95f) * shakeIntensity else 0f
    val shakeY = if (shakeIntensity > 0.1f) sin(engine.screenShakeRemaining * 120f + 1.3f) * shakeIntensity * 0.6f else 0f

    translate(left = shakeX, top = shakeY) {
        drawGrassAndRoad(geo, engine, palette)
        drawRoadsideProps(geo, engine.roadsideProps, palette, engine.activeWeather)
        drawPickups(geo, engine.pickups, engine.elapsedSeconds)
        drawTrafficCars(geo, engine.trafficCars, engine.elapsedSeconds, palette.headlightIntensity)
        drawParticles(geo, engine.particles)
        drawPlayerCar(geo, engine, palette.headlightIntensity)

        if (palette.ambientOverlay != Color.Transparent) {
            drawRect(color = palette.ambientOverlay, size = size)
        }

        if (engine.activeWeather == WeatherMode.RAIN) {
            drawRainAndLightning(engine)
        }

        if (engine.nitroSecondsLeft > 0f) {
            drawNitroSpeedLines(engine.roadScrollOffset)
        }
    }
}

private fun DrawScope.drawGrassAndRoad(
    geo: RoadGeometry,
    engine: DrivingGameEngine,
    palette: WeatherPalette
) {
    drawRect(color = palette.grassBase, size = size)

    val stripeHeight = size.height / 7f
    val stripeOffset = (engine.roadScrollOffset * stripeHeight * 2f) % (stripeHeight * 2f)
    var y = -stripeHeight * 2f + stripeOffset
    while (y < size.height + stripeHeight) {
        drawRect(
            color = palette.grassStripe,
            topLeft = Offset(0f, y),
            size = Size(size.width, stripeHeight)
        )
        y += stripeHeight * 2f
    }

    // Road shoulder shadow
    drawRect(
        color = Color(0xFF0E1418),
        topLeft = Offset(geo.roadLeft - geo.kerbWidth - 4f, 0f),
        size = Size(geo.roadWidth + (geo.kerbWidth + 4f) * 2f, size.height)
    )

    // Scrolling kerbs
    val kerbSegmentHeight = size.height / 16f
    val kerbOffset = (engine.roadScrollOffset * kerbSegmentHeight * 2f) % (kerbSegmentHeight * 2f)
    var ky = -kerbSegmentHeight * 2f + kerbOffset
    var isAccent = true
    while (ky < size.height + kerbSegmentHeight) {
        val kerbColor = if (isAccent) palette.kerbAccent else palette.kerbLight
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
        isAccent = !isAccent
    }

    // Asphalt road surface
    drawRect(
        color = palette.roadBase,
        topLeft = Offset(geo.roadLeft, 0f),
        size = Size(geo.roadWidth, size.height)
    )

    for (lane in 0 until engine.laneCount) {
        if (lane % 2 == 1) {
            drawRect(
                color = palette.roadAltLane,
                topLeft = Offset(geo.roadLeft + lane * geo.laneWidth, 0f),
                size = Size(geo.laneWidth, size.height)
            )
        }
    }

    // Wet sheen highlights during Rain
    if (engine.activeWeather == WeatherMode.RAIN) {
        val sheenBrush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                Color(0x1880DEEA),
                Color.Transparent,
                Color(0x1490CAF9),
                Color.Transparent
            ),
            startX = geo.roadLeft,
            endX = geo.roadRight
        )
        drawRect(
            brush = sheenBrush,
            topLeft = Offset(geo.roadLeft, 0f),
            size = Size(geo.roadWidth, size.height)
        )
    }

    // Outer solid lane boundaries
    val edgeLineWidth = 4f
    drawRect(
        color = palette.edgeLine,
        topLeft = Offset(geo.roadLeft + 4f, 0f),
        size = Size(edgeLineWidth, size.height)
    )
    drawRect(
        color = palette.edgeLine,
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
                color = palette.dashLine,
                start = Offset(x, dy),
                end = Offset(x, dy + dashLength),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round
            )
            dy += dashPeriod
        }
    }
}

private fun DrawScope.drawRoadsideProps(
    geo: RoadGeometry,
    props: List<RoadsideProp>,
    palette: WeatherPalette,
    weather: WeatherMode
) {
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
                    color = palette.treeOuter,
                    radius = r,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = palette.treeInner,
                    radius = r * 0.72f,
                    center = Offset(cx - r * 0.16f, cy - r * 0.16f)
                )
            }
            PropKind.BUSH -> {
                val r = (leftVergeWidth * 0.18f).coerceIn(7f, 16f)
                drawCircle(
                    color = palette.treeOuter,
                    radius = r,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = palette.treeInner,
                    radius = r * 0.65f,
                    center = Offset(cx - 2f, cy - 2f)
                )
            }
            PropKind.LAMP -> {
                val lampX = if (prop.isLeft) geo.roadLeft - geo.kerbWidth - 8f else geo.roadRight + geo.kerbWidth + 8f
                val armEndX = if (prop.isLeft) geo.roadLeft + 10f else geo.roadRight - 10f
                drawLine(
                    color = Color(0xFF78909C),
                    start = Offset(lampX, cy),
                    end = Offset(armEndX, cy),
                    strokeWidth = 4f,
                    cap = StrokeCap.Round
                )
                val haloRadius = if (weather == WeatherMode.NIGHT) 44f else 20f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.lampHalo, Color.Transparent),
                        center = Offset(armEndX, cy),
                        radius = haloRadius
                    ),
                    radius = haloRadius,
                    center = Offset(armEndX, cy)
                )
                drawCircle(
                    color = Color(0xFFFFF59D),
                    radius = 5.5f,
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
        val cx = geo.laneCenterX(item.lanePos)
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
            PickupType.MAGNET -> {
                val r = baseRadius * 1.18f * pulse
                drawCircle(
                    color = Color(0x4CE040FB),
                    radius = r * 1.55f,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = Color(0xFF8E24AA),
                    radius = r,
                    center = Offset(cx, cy)
                )
                // Crisp U-shaped horseshoe magnet glyph
                val uWidth = r * 0.88f
                val uHeight = r * 0.72f
                val strokeW = r * 0.25f
                val topY = cy - r * 0.46f
                val midY = cy + r * 0.04f
                // Left & right legs
                drawLine(
                    color = Color(0xFFFF5252),
                    start = Offset(cx - uWidth / 2f, topY + r * 0.24f),
                    end = Offset(cx - uWidth / 2f, midY),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Butt
                )
                drawLine(
                    color = Color(0xFFFF5252),
                    start = Offset(cx + uWidth / 2f, topY + r * 0.24f),
                    end = Offset(cx + uWidth / 2f, midY),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Butt
                )
                // Bottom curve of horseshoe
                drawArc(
                    color = Color(0xFFFF5252),
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(cx - uWidth / 2f, midY - uHeight / 2f),
                    size = Size(uWidth, uHeight),
                    style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                )
                // Silver metallic poles at the top tips
                drawLine(
                    color = Color(0xFFECEFF1),
                    start = Offset(cx - uWidth / 2f, topY),
                    end = Offset(cx - uWidth / 2f, topY + r * 0.24f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Butt
                )
                drawLine(
                    color = Color(0xFFECEFF1),
                    start = Offset(cx + uWidth / 2f, topY),
                    end = Offset(cx + uWidth / 2f, topY + r * 0.24f),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Butt
                )
            }
        }
    }
}

private fun DrawScope.drawTrafficCars(
    geo: RoadGeometry,
    trafficCars: List<TrafficCar>,
    elapsedSeconds: Float,
    headlightIntensity: Float
) {
    for (car in trafficCars) {
        val cx = geo.laneCenterX(car.lanePos)
        val cy = car.y * size.height
        val carW = geo.laneWidth * car.type.widthFactor
        val carH = size.height * car.type.heightNormalized

        when (car.type) {
            TrafficType.TRUCK -> drawTruck(cx, cy, carW, carH, car.type.bodyColor, car.type.accentColor)
            TrafficType.POLICE -> drawPoliceCar(geo, car, cx, cy, carW, carH, elapsedSeconds)
            else -> {
                if (headlightIntensity > 0.35f) {
                    // Soft radial headlight glow on traffic cars in Night / Rain
                    val glowCenter = Offset(cx, cy - carH * 0.56f)
                    val glowRadius = carW * 0.72f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x45FFF59D), Color.Transparent),
                            center = glowCenter,
                            radius = glowRadius
                        ),
                        radius = glowRadius,
                        center = glowCenter
                    )
                }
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
}

private fun DrawScope.drawPoliceCar(
    geo: RoadGeometry,
    car: TrafficCar,
    cx: Float,
    cy: Float,
    width: Float,
    height: Float,
    elapsedSeconds: Float
) {
    val tilt = ((car.targetLane - car.lanePos) * 18f).coerceIn(-14f, 14f)
    val sirenPhase = ((elapsedSeconds * 11f).toInt() % 2 == 0)

    // Flashing red/blue siren ambient glow on the asphalt
    val leftGlowColor = if (sirenPhase) Color(0x70FF1744) else Color(0x302979FF)
    val rightGlowColor = if (sirenPhase) Color(0x302979FF) else Color(0x702979FF)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(leftGlowColor, Color.Transparent),
            center = Offset(cx - width * 0.35f, cy),
            radius = width * 1.15f
        ),
        radius = width * 1.15f,
        center = Offset(cx - width * 0.35f, cy)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(rightGlowColor, Color.Transparent),
            center = Offset(cx + width * 0.35f, cy),
            radius = width * 1.15f
        ),
        radius = width * 1.15f,
        center = Offset(cx + width * 0.35f, cy)
    )

    rotate(degrees = tilt, pivot = Offset(cx, cy)) {
        drawStandardCar(
            cx = cx,
            cy = cy,
            width = width,
            height = height,
            bodyColor = TrafficType.POLICE.bodyColor,
            accentColor = TrafficType.POLICE.accentColor,
            isTaxi = false,
            stripeColor = null,
            alpha = 1f
        )

        // Roof lightbar (left red, right blue, alternating bright flash)
        val barW = width * 0.62f
        val barH = height * 0.085f
        val barTop = cy - height * 0.04f
        drawRoundRect(
            color = if (sirenPhase) Color(0xFFFF1744) else Color(0xFF7F0000),
            topLeft = Offset(cx - barW / 2f, barTop),
            size = Size(barW / 2f, barH),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawRoundRect(
            color = if (!sirenPhase) Color(0xFF2979FF) else Color(0xFF0D47A1),
            topLeft = Offset(cx, barTop),
            size = Size(barW / 2f, barH),
            cornerRadius = CornerRadius(4f, 4f)
        )
    }

    // Clear blinking telegraph arrow before Police weaves into an adjacent lane
    val pendingLane = car.pendingSwitchLane
    if (pendingLane != null && ((elapsedSeconds * 14f).toInt() % 2 == 0)) {
        val dir = if (pendingLane > car.lane) 1f else -1f
        val arrowCenterX = cx + dir * (geo.laneWidth * 0.52f)
        val arrowSize = width * 0.24f
        val arrowPath = Path().apply {
            moveTo(arrowCenterX + dir * arrowSize, cy)
            lineTo(arrowCenterX - dir * arrowSize * 0.55f, cy - arrowSize * 0.8f)
            lineTo(arrowCenterX - dir * arrowSize * 0.55f, cy + arrowSize * 0.8f)
            close()
        }
        drawPath(path = arrowPath, color = Color(0xFFFFD54F))
    }
}

private fun DrawScope.drawPlayerCar(
    geo: RoadGeometry,
    engine: DrivingGameEngine,
    headlightIntensity: Float
) {
    val cx = geo.laneCenterX(engine.playerLanePos)
    val cy = engine.playerY * size.height
    val carW = geo.laneWidth * engine.playerWidthFactor
    val carH = size.height * engine.playerHeightNormalized

    val alpha = if (engine.invulnerableRemaining > 0f) {
        val blink = sin(engine.invulnerableRemaining * 32f)
        if (blink > 0f) 0.95f else 0.45f
    } else {
        1f
    }

    val skin = engine.currentSkin

    // Pulsing magenta magnetic field ring when Magnet power-up is active
    if (engine.magnetSecondsLeft > 0f) {
        val wave = (engine.elapsedSeconds * 2.2f) % 1f
        val ringR = carH * (0.75f + wave * 0.95f)
        val ringAlpha = (1f - wave) * 0.55f
        drawCircle(
            color = Color(0xFFE040FB).copy(alpha = ringAlpha),
            radius = ringR,
            center = Offset(cx, cy),
            style = Stroke(width = 4f)
        )
        drawCircle(
            color = Color(0x22EA80FC),
            radius = carH * 0.95f,
            center = Offset(cx, cy)
        )
    }

    rotate(degrees = engine.playerTiltDeg, pivot = Offset(cx, cy)) {
        // Headlight beams (longer and brighter in Night / Rain!)
        val beamHeight = if (headlightIntensity > 0.35f) carH * 2.35f else carH * 1.15f
        val beamSpread = if (headlightIntensity > 0.35f) carW * 1.05f else carW * 0.72f
        val leftBeam = Path().apply {
            moveTo(cx - carW * 0.32f, cy - carH * 0.46f)
            lineTo(cx - beamSpread, cy - carH * 0.46f - beamHeight)
            lineTo(cx + carW * 0.08f, cy - carH * 0.46f - beamHeight)
            close()
        }
        val rightBeam = Path().apply {
            moveTo(cx + carW * 0.32f, cy - carH * 0.46f)
            lineTo(cx - carW * 0.08f, cy - carH * 0.46f - beamHeight)
            lineTo(cx + beamSpread, cy - carH * 0.46f - beamHeight)
            close()
        }
        val beamBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0x00FFFDE7),
                Color(0xFFFFF9C4).copy(alpha = headlightIntensity)
            ),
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

    // Four tires
    val wheelW = width * 0.16f
    val wheelH = height * 0.20f
    val wheelColor = Color(0xFF15191C).copy(alpha = alpha)
    drawRoundRect(wheelColor, Offset(left - wheelW * 0.35f, top + height * 0.14f), Size(wheelW, wheelH), CornerRadius(4f, 4f))
    drawRoundRect(wheelColor, Offset(left + width - wheelW * 0.65f, top + height * 0.14f), Size(wheelW, wheelH), CornerRadius(4f, 4f))
    drawRoundRect(wheelColor, Offset(left - wheelW * 0.35f, top + height * 0.66f), Size(wheelW, wheelH), CornerRadius(4f, 4f))
    drawRoundRect(wheelColor, Offset(left + width - wheelW * 0.65f, top + height * 0.66f), Size(wheelW, wheelH), CornerRadius(4f, 4f))

    // Main body
    drawRoundRect(
        color = bodyColor.copy(alpha = alpha),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = bodyCorner
    )

    // Optional racing stripes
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

    if (hasSpoiler) {
        drawRoundRect(
            color = Color(0xFF1A1A1A).copy(alpha = alpha),
            topLeft = Offset(left + width * 0.06f, top + height * 0.87f),
            size = Size(width * 0.88f, height * 0.07f),
            cornerRadius = CornerRadius(4f, 4f)
        )
    }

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

    drawRoundRect(
        color = Color(0x55000000),
        topLeft = Offset(left + 6f, top + 8f),
        size = Size(width, height),
        cornerRadius = CornerRadius(10f, 10f)
    )

    val cabH = height * 0.28f
    drawRoundRect(
        color = cabColor,
        topLeft = Offset(left + width * 0.06f, top),
        size = Size(width * 0.88f, cabH),
        cornerRadius = CornerRadius(10f, 10f)
    )
    drawRoundRect(
        color = Color(0xFF263238),
        topLeft = Offset(left + width * 0.14f, top + cabH * 0.18f),
        size = Size(width * 0.72f, cabH * 0.42f),
        cornerRadius = CornerRadius(6f, 6f)
    )

    val trailerTop = top + cabH + height * 0.03f
    val trailerH = height - cabH - height * 0.03f
    drawRoundRect(
        color = trailerColor,
        topLeft = Offset(left, trailerTop),
        size = Size(width, trailerH),
        cornerRadius = CornerRadius(8f, 8f)
    )
    for (i in 1..3) {
        val ry = trailerTop + trailerH * (i * 0.24f)
        drawLine(
            color = Color(0xFFCFD8DC),
            start = Offset(left + width * 0.08f, ry),
            end = Offset(left + width * 0.92f, ry),
            strokeWidth = 3f
        )
    }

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

private fun DrawScope.drawRainAndLightning(engine: DrivingGameEngine) {
    for (drop in engine.rainDrops) {
        val startX = drop.x * size.width
        val startY = drop.y * size.height
        val endX = startX - size.width * 0.025f
        val endY = startY + drop.length * size.height
        drawLine(
            color = Color(0x70B3E5FC),
            start = Offset(startX, startY),
            end = Offset(endX, endY),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round
        )
    }
    if (engine.lightningFlashAlpha > 0.01f) {
        drawRect(
            color = Color.White.copy(alpha = engine.lightningFlashAlpha),
            size = size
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
