package com.example.myapplication.game

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.myapplication.ui.theme.MyApplicationTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private const val PREFS_NAME = "turbo_lane_prefs"
private const val KEY_BEST_SCORE = "best_score"

@Composable
fun DrivingGameScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember(context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    val engine = remember {
        DrivingGameEngine(
            initialBestScore = prefs.getInt(KEY_BEST_SCORE, 0),
            onHapticEvent = { event ->
                when (event) {
                    GameHapticEvent.LANE_CHANGE,
                    GameHapticEvent.COIN -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    GameHapticEvent.NEAR_MISS,
                    GameHapticEvent.POWERUP,
                    GameHapticEvent.SHIELD_BREAK,
                    GameHapticEvent.CRASH -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            },
            onBestScoreChanged = { newBest ->
                prefs.edit().putInt(KEY_BEST_SCORE, newBest).apply()
            }
        )
    }

    // Automatically pause if app goes into background
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, engine) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && engine.status == GameStatus.PLAYING) {
                engine.togglePause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Frame-rate independent game loop
    LaunchedEffect(engine.status) {
        if (engine.status == GameStatus.PAUSED) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameTimeNanos ->
                if (lastFrameNanos != 0L) {
                    val dt = (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
                    engine.update(dt)
                }
                lastFrameNanos = frameTimeNanos
            }
        }
    }

    DrivingGameContent(engine = engine, modifier = modifier)
}

@Composable
internal fun DrivingGameContent(
    engine: DrivingGameEngine,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 36.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF1B5E20))
            .pointerInput(engine) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (engine.status != GameStatus.PLAYING) return@awaitEachGesture

                    var anchorX = down.position.x
                    var swiped = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!swiped) {
                                if (down.position.x < size.width / 2f) {
                                    engine.moveLeft()
                                } else {
                                    engine.moveRight()
                                }
                            }
                            break
                        }

                        val dx = change.position.x - anchorX
                        if (abs(dx) >= swipeThresholdPx) {
                            if (dx < 0f) engine.moveLeft() else engine.moveRight()
                            anchorX = change.position.x
                            swiped = true
                            change.consume()
                        }
                    }
                }
            }
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val roadGeo = remember(widthPx, heightPx, engine.laneCount) {
            computeRoadGeometry(Size(widthPx, heightPx), engine.laneCount)
        }

        // Game world Canvas (re-draws smoothly on frameTick)
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Read frameTick so Compose invalidates Canvas every frame
            val tick = engine.frameTick
            if (tick >= 0L) {
                drawDrivingWorld(engine)
            }
        }

        // Crisp floating score & event popups
        engine.floatingFeedbacks.forEach { fb ->
            val xPx = roadGeo.laneCenterX(fb.lanePos)
            val yPx = fb.yNormalized * heightPx
            Text(
                text = fb.text,
                color = fb.color,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (xPx - 70f).roundToInt(),
                            y = yPx.roundToInt()
                        )
                    }
                    .alpha(fb.life.coerceIn(0f, 1f))
                    .background(Color(0x88000000), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        // Top HUD during Playing / Paused
        if (engine.status == GameStatus.PLAYING || engine.status == GameStatus.PAUSED) {
            GameHudOverlay(
                score = engine.score,
                bestScore = engine.bestScore,
                coins = engine.coins,
                speedKmh = engine.speedKmh,
                hasShield = engine.hasShield,
                nitroSecondsLeft = engine.nitroSecondsLeft,
                onPauseClick = { engine.togglePause() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        // Brief fading control hint at the start of a run
        if (engine.status == GameStatus.PLAYING && engine.elapsedSeconds < 3.2f) {
            val hintAlpha = (1f - (engine.elapsedSeconds - 2f).coerceAtLeast(0f) / 1.2f)
                .coerceIn(0f, 1f)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 26.dp, start = 20.dp, end = 20.dp)
                    .fillMaxWidth()
                    .alpha(hintAlpha),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HintChip("◀ 点左侧向左")
                HintChip("点右侧向右 ▶")
            }
        }

        // Overlays for Ready / Paused / Game Over
        when (engine.status) {
            GameStatus.READY -> StartMenuOverlay(
                bestScore = engine.bestScore,
                selectedSkinIndex = engine.selectedSkinIndex,
                onSelectSkin = { engine.selectSkin(it) },
                onStartClick = { engine.startNewGame() }
            )
            GameStatus.PAUSED -> PauseOverlay(
                onResume = { engine.resumeGame() },
                onRestart = { engine.startNewGame() },
                onMenu = { engine.returnToMenu() }
            )
            GameStatus.GAME_OVER -> GameOverOverlay(
                score = engine.score,
                bestScore = engine.bestScore,
                isNewRecord = engine.isNewRecord,
                coins = engine.coins,
                nearMissCount = engine.nearMissCount,
                onRestart = { engine.startNewGame() },
                onMenu = { engine.returnToMenu() }
            )
            GameStatus.PLAYING -> Unit
        }
    }
}

@Composable
private fun HintChip(text: String) {
    Surface(
        color = Color(0x99000000),
        shape = RoundedCornerShape(20.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun GameHudOverlay(
    score: Int,
    bestScore: Int,
    coins: Int,
    speedKmh: Int,
    hasShield: Boolean,
    nitroSecondsLeft: Float,
    onPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Score block
            Surface(
                color = Color(0xB8111827),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Text(
                        text = "$score",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        lineHeight = 26.sp
                    )
                    Text(
                        text = "最高 $bestScore",
                        color = Color(0xFFB0BEC5),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // Speed & Coin pills + Pause button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = Color(0xB8111827),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "$speedKmh km/h",
                            color = if (nitroSecondsLeft > 0f) Color(0xFF40C4FF) else Color(0xFF81C784),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "● $coins",
                            color = Color(0xFFFFD54F),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    color = Color(0xB8111827),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPauseClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "❚❚",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Active power-up status indicators
        if (hasShield || nitroSecondsLeft > 0f) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasShield) {
                    Surface(
                        color = Color(0xCC006064),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = "🛡 护盾已激活",
                            color = Color(0xFFE0F7FA),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                if (nitroSecondsLeft > 0f) {
                    Surface(
                        color = Color(0xCCBF360C),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "⚡ 氮气加速",
                                color = Color(0xFFFFE082),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            LinearProgressIndicator(
                                progress = { (nitroSecondsLeft / 3.6f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .width(54.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = Color(0xFFFFD54F),
                                trackColor = Color(0x55FFFFFF)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StartMenuOverlay(
    bestScore: Int,
    selectedSkinIndex: Int,
    onSelectSkin: (Int) -> Unit,
    onStartClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 156.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xEB111827),
            shape = RoundedCornerShape(26.dp),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "极速车道",
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "躲避车流 · 极限超车 · 收集道具",
                    color = Color(0xFFB0BEC5),
                    fontSize = 14.sp
                )

                if (bestScore > 0) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        color = Color(0x33FFD54F),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = "🏆 历史最高分：$bestScore",
                            color = Color(0xFFFFD54F),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "选择你的赛车涂装",
                    color = Color(0xFFCFD8DC),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerCarSkins.forEachIndexed { index, skin ->
                        val selected = index == selectedSkinIndex
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectSkin(index) }
                                .padding(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(skin.bodyColor)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) Color.White else Color(0x55FFFFFF),
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = skin.name,
                                color = if (selected) Color.White else Color(0xFF90A4AE),
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = onStartClick,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE53935),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    Text(
                        text = "开始驾驶",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "玩法：点击屏幕左/右半区，或左右滑动切换车道\n吃护盾可抵挡一次碰撞，吃氮气可无敌冲刺",
                    color = Color(0xFF90A4AE),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
private fun PauseOverlay(
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xF0111827),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "游戏暂停",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onResume,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF43A047)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("继续驾驶", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onRestart,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("重新开始", color = Color.White, fontSize = 15.sp)
                }
                OutlinedButton(
                    onClick = onMenu,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("返回主菜单", color = Color(0xFFB0BEC5), fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun GameOverOverlay(
    score: Int,
    bestScore: Int,
    isNewRecord: Boolean,
    coins: Int,
    nearMissCount: Int,
    onRestart: () -> Unit,
    onMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xF2111827),
            shape = RoundedCornerShape(26.dp),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "发生碰撞!",
                    color = Color(0xFFFF5252),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black
                )

                if (isNewRecord && score > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = Color(0x33FFD54F),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "🎉 刷新最高纪录!",
                            color = Color(0xFFFFD54F),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "$score",
                    color = Color.White,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "本局得分 · 最高 $bestScore",
                    color = Color(0xFFB0BEC5),
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        label = "收集金币",
                        value = "$coins",
                        accent = Color(0xFFFFD54F),
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        label = "极限超车",
                        value = "$nearMissCount 次",
                        accent = Color(0xFF40C4FF),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))
                Button(
                    onClick = onRestart,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE53935),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text(
                        text = "再来一局",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onMenu,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("更换赛车 / 主菜单", color = Color(0xFFCFD8DC), fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF1F2937),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = Color(0xFF9CA3AF),
                fontSize = 12.sp
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DrivingGameStartPreview() {
    val engine = remember { DrivingGameEngine(initialBestScore = 1280) }
    MyApplicationTheme {
        DrivingGameContent(engine = engine)
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DrivingGamePlayingPreview() {
    val engine = remember {
        DrivingGameEngine(initialBestScore = 1280).apply {
            startNewGame()
            trafficCars.add(TrafficCar(100, lane = 0, y = 0.25f, type = TrafficType.TRUCK))
            trafficCars.add(TrafficCar(101, lane = 2, y = 0.42f, type = TrafficType.TAXI))
            trafficCars.add(TrafficCar(102, lane = 3, y = 0.58f, type = TrafficType.SPORT))
            pickups.add(PickupItem(200, lane = 1, y = 0.35f, type = PickupType.COIN))
            pickups.add(PickupItem(201, lane = 1, y = 0.43f, type = PickupType.COIN))
            pickups.add(PickupItem(202, lane = 2, y = 0.22f, type = PickupType.SHIELD))
        }
    }
    MyApplicationTheme {
        DrivingGameContent(engine = engine)
    }
}
