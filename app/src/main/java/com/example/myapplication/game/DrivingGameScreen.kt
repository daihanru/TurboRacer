package com.example.myapplication.game

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
private const val KEY_SOUND_ENABLED = "sound_enabled"
private const val KEY_TILT_ENABLED = "tilt_enabled"
private const val KEY_WEATHER_PREF = "weather_pref"
private const val KEY_LANGUAGE = "game_language"

@Composable
fun DrivingGameScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val prefs = remember(context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    val sensorManager = remember(context) {
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    val hasAccelerometer = remember(sensorManager) {
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    }

    var soundEnabled by remember {
        mutableStateOf(prefs.getBoolean(KEY_SOUND_ENABLED, true))
    }
    var tiltEnabled by remember {
        mutableStateOf(hasAccelerometer && prefs.getBoolean(KEY_TILT_ENABLED, false))
    }
    var language by remember {
        val saved = prefs.getString(KEY_LANGUAGE, null)
        val initial = GameLanguage.entries.firstOrNull { it.name == saved } ?: defaultGameLanguage()
        mutableStateOf(initial)
    }

    val initialWeatherPref = remember {
        val saved = prefs.getString(KEY_WEATHER_PREF, WeatherPreference.AUTO.name)
        WeatherPreference.entries.firstOrNull { it.name == saved } ?: WeatherPreference.AUTO
    }

    val soundManager = remember(context) {
        GameSoundManager(context, initialEnabled = soundEnabled)
    }

    DisposableEffect(soundManager) {
        onDispose { soundManager.release() }
    }

    val engine = remember {
        DrivingGameEngine(
            initialBestScore = prefs.getInt(KEY_BEST_SCORE, 0),
            initialWeatherPreference = initialWeatherPref,
            onGameEvent = { event ->
                when (event) {
                    GameHapticEvent.LANE_CHANGE -> {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        soundManager.play(SoundEffect.LANE_CHANGE)
                    }
                    GameHapticEvent.COIN -> {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        soundManager.play(SoundEffect.COIN)
                    }
                    GameHapticEvent.NEAR_MISS -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        soundManager.play(SoundEffect.NEAR_MISS)
                    }
                    GameHapticEvent.POWERUP -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        soundManager.play(SoundEffect.POWERUP)
                    }
                    GameHapticEvent.SHIELD_BREAK -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        soundManager.play(SoundEffect.SHIELD_BREAK)
                    }
                    GameHapticEvent.CRASH -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        soundManager.play(SoundEffect.CRASH)
                    }
                    GameHapticEvent.POLICE_SIREN -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        soundManager.play(SoundEffect.POLICE_SIREN)
                    }
                }
            },
            onBestScoreChanged = { newBest ->
                prefs.edit().putInt(KEY_BEST_SCORE, newBest).apply()
            }
        )
    }

    // Pause game and engine sound when app goes into background
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, engine, soundManager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                soundManager.pauseEngine()
                if (engine.status == GameStatus.PLAYING) {
                    engine.togglePause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Register accelerometer listener only while actively playing with tilt enabled
    DisposableEffect(tiltEnabled, engine.status, sensorManager) {
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (!tiltEnabled || engine.status != GameStatus.PLAYING || accelerometer == null) {
            return@DisposableEffect onDispose {}
        }

        var filteredX = 0f
        var initialized = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rawX = event.values[0]
                filteredX = if (!initialized) {
                    initialized = true
                    rawX
                } else {
                    filteredX + 0.22f * (rawX - filteredX)
                }
                engine.updateTiltInput(filteredX)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    // Keep continuous engine sound pitch synced with vehicle speed & status
    LaunchedEffect(engine.status, engine.speedKmh, engine.nitroSecondsLeft > 0f, soundEnabled) {
        soundManager.setEnabled(soundEnabled)
        soundManager.updateEngine(
            isPlaying = engine.status == GameStatus.PLAYING,
            speedKmh = engine.speedKmh,
            isNitro = engine.nitroSecondsLeft > 0f
        )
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

    DrivingGameContent(
        engine = engine,
        language = language,
        soundEnabled = soundEnabled,
        tiltEnabled = tiltEnabled,
        hasAccelerometer = hasAccelerometer,
        onToggleLanguage = {
            val next = language.toggled()
            language = next
            prefs.edit().putString(KEY_LANGUAGE, next.name).apply()
        },
        onToggleSound = {
            soundEnabled = !soundEnabled
            soundManager.setEnabled(soundEnabled)
            prefs.edit().putBoolean(KEY_SOUND_ENABLED, soundEnabled).apply()
        },
        onToggleTilt = {
            if (hasAccelerometer) {
                tiltEnabled = !tiltEnabled
                prefs.edit().putBoolean(KEY_TILT_ENABLED, tiltEnabled).apply()
            }
        },
        onSelectWeather = { pref ->
            engine.selectWeatherPreference(pref)
            prefs.edit().putString(KEY_WEATHER_PREF, pref.name).apply()
        },
        modifier = modifier
    )
}

@Composable
internal fun DrivingGameContent(
    engine: DrivingGameEngine,
    language: GameLanguage,
    soundEnabled: Boolean,
    tiltEnabled: Boolean,
    hasAccelerometer: Boolean,
    onToggleLanguage: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleTilt: () -> Unit,
    onSelectWeather: (WeatherPreference) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = remember(language) { stringsFor(language) }
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 36.dp.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0E1A14))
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

        Canvas(modifier = Modifier.fillMaxSize()) {
            val tick = engine.frameTick
            if (tick >= 0L) {
                drawDrivingWorld(engine)
            }
        }

        // Crisp floating score & event popups (dynamically localized)
        engine.floatingFeedbacks.forEach { fb ->
            val xPx = roadGeo.laneCenterX(fb.lanePos)
            val yPx = fb.yNormalized * heightPx
            Text(
                text = strings.feedbackText(fb.kind),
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
            val weatherBannerText = when (engine.weatherBannerMode) {
                WeatherMode.DAY -> strings.weatherBannerDay
                WeatherMode.NIGHT -> strings.weatherBannerNight
                WeatherMode.RAIN -> strings.weatherBannerRain
                null -> null
            }
            GameHudOverlay(
                strings = strings,
                score = engine.score,
                bestScore = engine.bestScore,
                coins = engine.coins,
                speedKmh = engine.speedKmh,
                hasShield = engine.hasShield,
                nitroSecondsLeft = engine.nitroSecondsLeft,
                magnetSecondsLeft = engine.magnetSecondsLeft,
                policeAlertRemaining = engine.policeAlertRemaining,
                weatherBannerText = weatherBannerText,
                soundEnabled = soundEnabled,
                onToggleSound = onToggleSound,
                onPauseClick = { engine.togglePause() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }

        // Brief fading control hint at the start of a run
        if (engine.status == GameStatus.PLAYING && engine.elapsedSeconds < 3.4f) {
            val hintAlpha = (1f - (engine.elapsedSeconds - 2.1f).coerceAtLeast(0f) / 1.3f)
                .coerceIn(0f, 1f)
            if (tiltEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 26.dp)
                        .alpha(hintAlpha)
                ) {
                    HintChip(strings.hintTiltBottom)
                }
            } else {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 26.dp, start = 20.dp, end = 20.dp)
                        .fillMaxWidth()
                        .alpha(hintAlpha),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HintChip(strings.hintTapLeft)
                    HintChip(strings.hintTapRight)
                }
            }
        }

        // Overlays for Ready / Paused / Game Over
        when (engine.status) {
            GameStatus.READY -> StartMenuOverlay(
                strings = strings,
                bestScore = engine.bestScore,
                selectedSkinIndex = engine.selectedSkinIndex,
                weatherPreference = engine.weatherPreference,
                soundEnabled = soundEnabled,
                tiltEnabled = tiltEnabled,
                hasAccelerometer = hasAccelerometer,
                onToggleLanguage = onToggleLanguage,
                onSelectSkin = { engine.selectSkin(it) },
                onSelectWeather = onSelectWeather,
                onToggleSound = onToggleSound,
                onToggleTilt = onToggleTilt,
                onStartClick = { engine.startNewGame() }
            )
            GameStatus.PAUSED -> PauseOverlay(
                strings = strings,
                soundEnabled = soundEnabled,
                tiltEnabled = tiltEnabled,
                hasAccelerometer = hasAccelerometer,
                onToggleLanguage = onToggleLanguage,
                onToggleSound = onToggleSound,
                onToggleTilt = onToggleTilt,
                onResume = { engine.resumeGame() },
                onRestart = { engine.startNewGame() },
                onMenu = { engine.returnToMenu() }
            )
            GameStatus.GAME_OVER -> GameOverOverlay(
                strings = strings,
                score = engine.score,
                bestScore = engine.bestScore,
                isNewRecord = engine.isNewRecord,
                coins = engine.coins,
                nearMissCount = engine.nearMissCount,
                policeEvadedCount = engine.policeEvadedCount,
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
    strings: GameStrings,
    score: Int,
    bestScore: Int,
    coins: Int,
    speedKmh: Int,
    hasShield: Boolean,
    nitroSecondsLeft: Float,
    magnetSecondsLeft: Float,
    policeAlertRemaining: Float,
    weatherBannerText: String?,
    soundEnabled: Boolean,
    onToggleSound: () -> Unit,
    onPauseClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xBD111827),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                    Text(
                        text = "$score",
                        color = Color.White,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Black,
                        lineHeight = 25.sp
                    )
                    Text(
                        text = strings.bestShort(bestScore),
                        color = Color(0xFFB0BEC5),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Surface(
                    color = Color(0xBD111827),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "$speedKmh km/h",
                            color = if (nitroSecondsLeft > 0f) Color(0xFF40C4FF) else Color(0xFF81C784),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "● $coins",
                            color = Color(0xFFFFD54F),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    color = Color(0xBD111827),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleSound)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (soundEnabled) "🔊" else "🔇",
                            fontSize = 15.sp
                        )
                    }
                }

                Surface(
                    color = Color(0xBD111827),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPauseClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "❚❚",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Active power-up status pills
        if (hasShield || nitroSecondsLeft > 0f || magnetSecondsLeft > 0f) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasShield) {
                    Surface(
                        color = Color(0xCC006064),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = strings.shieldHud,
                            color = Color(0xFFE0F7FA),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
                if (nitroSecondsLeft > 0f) {
                    Surface(
                        color = Color(0xCCBF360C),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = strings.nitroHud,
                                color = Color(0xFFFFE082),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            LinearProgressIndicator(
                                progress = { (nitroSecondsLeft / 3.6f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = Color(0xFFFFD54F),
                                trackColor = Color(0x55FFFFFF)
                            )
                        }
                    }
                }
                if (magnetSecondsLeft > 0f) {
                    Surface(
                        color = Color(0xCC6A1B9A),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = strings.magnetHud,
                                color = Color(0xFFF3E5F5),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            LinearProgressIndicator(
                                progress = { (magnetSecondsLeft / 6.5f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = Color(0xFFEA80FC),
                                trackColor = Color(0x55FFFFFF)
                            )
                        }
                    }
                }
            }
        }

        // Police chase & weather transition banners
        if (policeAlertRemaining > 0f) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                    color = Color(0xDDB71C1C),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.border(1.5.dp, Color(0xFF448AFF), RoundedCornerShape(18.dp))
                ) {
                    Text(
                        text = strings.policeAlert,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        } else if (weatherBannerText != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Surface(
                    color = Color(0xCC1E293B),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text(
                        text = weatherBannerText,
                        color = Color(0xFFE2E8F0),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StartMenuOverlay(
    strings: GameStrings,
    bestScore: Int,
    selectedSkinIndex: Int,
    weatherPreference: WeatherPreference,
    soundEnabled: Boolean,
    tiltEnabled: Boolean,
    hasAccelerometer: Boolean,
    onToggleLanguage: () -> Unit,
    onSelectSkin: (Int) -> Unit,
    onSelectWeather: (WeatherPreference) -> Unit,
    onToggleSound: () -> Unit,
    onToggleTilt: () -> Unit,
    onStartClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x5A000000))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 148.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = Color(0xEB111827),
            shape = RoundedCornerShape(24.dp),
            shadowElevation = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top language switcher aligned cleanly to the right
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        color = Color(0xFF1F2937),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onToggleLanguage)
                    ) {
                        Text(
                            text = strings.languageToggle,
                            color = Color(0xFFE2E8F0),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "TURBO RACER",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = strings.subtitle,
                    color = Color(0xFFB0BEC5),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )

                if (bestScore > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0x33FFD54F),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = strings.bestScoreBanner(bestScore),
                            color = Color(0xFFFFD54F),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerCarSkins.forEachIndexed { index, skin ->
                        val selected = index == selectedSkinIndex
                        val skinLabel = strings.skinNames.getOrElse(index) { skin.name }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectSkin(index) }
                                .padding(3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(skin.bodyColor)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) Color.White else Color(0x55FFFFFF),
                                        shape = CircleShape
                                    )
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = skinLabel,
                                color = if (selected) Color.White else Color(0xFF90A4AE),
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                // Weather selector chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WeatherPreference.entries.forEach { pref ->
                        val selected = pref == weatherPreference
                        Surface(
                            color = if (selected) Color(0xFF2563EB) else Color(0xFF1F2937),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectWeather(pref) }
                        ) {
                            Text(
                                text = strings.weatherPrefLabel(pref),
                                color = if (selected) Color.White else Color(0xFFB0BEC5),
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                // Sound & Tilt control toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingTogglePill(
                        label = if (soundEnabled) strings.soundOn else strings.soundOff,
                        active = soundEnabled,
                        enabled = true,
                        onClick = onToggleSound,
                        modifier = Modifier.weight(1f)
                    )
                    SettingTogglePill(
                        label = when {
                            !hasAccelerometer -> strings.tiltUnsupported
                            tiltEnabled -> strings.tiltOn
                            else -> strings.touchMode
                        },
                        active = tiltEnabled,
                        enabled = hasAccelerometer,
                        onClick = onToggleTilt,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onStartClick,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE53935),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        text = strings.startButton,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Spacer(modifier = Modifier.height(9.dp))
                Text(
                    text = if (tiltEnabled) strings.hintTiltActive else strings.hintTouchActive,
                    color = Color(0xFF90A4AE),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun SettingTogglePill(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        !enabled -> Color(0xFF1A202C)
        active -> Color(0xFF15803D)
        else -> Color(0xFF1F2937)
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (enabled) Color.White else Color(0xFF6B7280),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp)
        )
    }
}

@Composable
private fun PauseOverlay(
    strings: GameStrings,
    soundEnabled: Boolean,
    tiltEnabled: Boolean,
    hasAccelerometer: Boolean,
    onToggleLanguage: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleTilt: () -> Unit,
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
                    text = strings.pauseTitle,
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingTogglePill(
                        label = if (soundEnabled) strings.soundOn else strings.soundOff,
                        active = soundEnabled,
                        enabled = true,
                        onClick = onToggleSound,
                        modifier = Modifier.weight(1f)
                    )
                    SettingTogglePill(
                        label = if (tiltEnabled) strings.tiltOnShort else strings.touchMode,
                        active = tiltEnabled,
                        enabled = hasAccelerometer,
                        onClick = onToggleTilt,
                        modifier = Modifier.weight(1f)
                    )
                }
                SettingTogglePill(
                    label = strings.languageToggle,
                    active = false,
                    enabled = true,
                    onClick = onToggleLanguage,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onResume,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF43A047)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(strings.resumeButton, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onRestart,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(strings.restartButton, color = Color.White, fontSize = 15.sp)
                }
                OutlinedButton(
                    onClick = onMenu,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(strings.backToMenuButton, color = Color(0xFFB0BEC5), fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun GameOverOverlay(
    strings: GameStrings,
    score: Int,
    bestScore: Int,
    isNewRecord: Boolean,
    coins: Int,
    nearMissCount: Int,
    policeEvadedCount: Int,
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
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = strings.gameOverTitle,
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
                            text = strings.newRecordBadge,
                            color = Color(0xFFFFD54F),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "$score",
                    color = Color.White,
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = strings.roundScoreSubtitle(bestScore),
                    color = Color(0xFFB0BEC5),
                    fontSize = 13.sp
                )

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatCard(
                        label = strings.statCoins,
                        value = "$coins",
                        accent = Color(0xFFFFD54F),
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        label = strings.statNearMiss,
                        value = "$nearMissCount",
                        accent = Color(0xFF40C4FF),
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        label = strings.statPoliceEvaded,
                        value = "$policeEvadedCount",
                        accent = Color(0xFF82B1FF),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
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
                        text = strings.playAgainButton,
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
                    Text(strings.menuAndSkinsButton, color = Color(0xFFCFD8DC), fontSize = 15.sp)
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
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 11.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = accent,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = Color(0xFF9CA3AF),
                fontSize = 11.sp
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DrivingGameStartPreview() {
    val engine = remember { DrivingGameEngine(initialBestScore = 2460) }
    MyApplicationTheme {
        DrivingGameContent(
            engine = engine,
            language = GameLanguage.ZH,
            soundEnabled = true,
            tiltEnabled = false,
            hasAccelerometer = true,
            onToggleLanguage = {},
            onToggleSound = {},
            onToggleTilt = {},
            onSelectWeather = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DrivingGameStartEnglishPreview() {
    val engine = remember {
        DrivingGameEngine(
            initialBestScore = 2460,
            initialWeatherPreference = WeatherPreference.NIGHT
        )
    }
    MyApplicationTheme {
        DrivingGameContent(
            engine = engine,
            language = GameLanguage.EN,
            soundEnabled = true,
            tiltEnabled = true,
            hasAccelerometer = true,
            onToggleLanguage = {},
            onToggleSound = {},
            onToggleTilt = {},
            onSelectWeather = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun DrivingGameNightPolicePreview() {
    val engine = remember {
        DrivingGameEngine(
            initialBestScore = 2460,
            initialWeatherPreference = WeatherPreference.NIGHT
        ).apply {
            startNewGame()
            trafficCars.add(
                TrafficCar(
                    id = 100,
                    lane = 2,
                    y = 0.34f,
                    type = TrafficType.POLICE,
                    pendingSwitchLane = 1,
                    switchWarningTimer = 0.4f
                )
            )
            trafficCars.add(TrafficCar(101, lane = 0, y = 0.50f, type = TrafficType.TAXI))
            pickups.add(PickupItem(200, lane = 1, y = 0.44f, type = PickupType.MAGNET))
            pickups.add(PickupItem(201, lane = 3, y = 0.30f, type = PickupType.COIN))
        }
    }
    MyApplicationTheme {
        DrivingGameContent(
            engine = engine,
            language = GameLanguage.EN,
            soundEnabled = true,
            tiltEnabled = true,
            hasAccelerometer = true,
            onToggleLanguage = {},
            onToggleSound = {},
            onToggleTilt = {},
            onSelectWeather = {}
        )
    }
}
