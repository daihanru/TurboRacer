package com.example.myapplication.game

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class DrivingGameEngine(
    initialBestScore: Int = 0,
    initialWeatherPreference: WeatherPreference = WeatherPreference.AUTO,
    private val onGameEvent: (GameHapticEvent) -> Unit = {},
    private val onBestScoreChanged: (Int) -> Unit = {}
) {
    val laneCount: Int = 4
    val playerY: Float = 0.78f
    val playerHeightNormalized: Float = 0.112f
    val playerWidthFactor: Float = 0.56f

    // Observed by Compose HUD
    var status by mutableStateOf(GameStatus.READY)
        private set
    var score by mutableIntStateOf(0)
        private set
    var bestScore by mutableIntStateOf(initialBestScore)
        private set
    var isNewRecord by mutableStateOf(false)
        private set
    var coins by mutableIntStateOf(0)
        private set
    var nearMissCount by mutableIntStateOf(0)
        private set
    var policeEvadedCount by mutableIntStateOf(0)
        private set
    var speedKmh by mutableIntStateOf(90)
        private set
    var hasShield by mutableStateOf(false)
        private set
    var nitroSecondsLeft by mutableFloatStateOf(0f)
        private set
    var magnetSecondsLeft by mutableFloatStateOf(0f)
        private set
    var policeAlertRemaining by mutableFloatStateOf(0f)
        private set
    var weatherBannerText by mutableStateOf<String?>(null)
        private set
    var selectedSkinIndex by mutableIntStateOf(0)
        private set
    var weatherPreference by mutableStateOf(initialWeatherPreference)
        private set
    var activeWeather by mutableStateOf(resolveInitialWeather(initialWeatherPreference))
        private set

    // Bumped once per frame to drive Canvas redraw without unnecessary HUD churn
    var frameTick by mutableLongStateOf(0L)
        private set

    // Floating score popups rendered in Compose overlay
    var floatingFeedbacks by mutableStateOf<List<FloatingFeedback>>(emptyList())
        private set

    // Mutable world state read by Canvas
    var targetLane: Int = 1
        private set
    var playerLanePos: Float = 1f
        private set
    var playerTiltDeg: Float = 0f
        private set
    var roadScrollOffset: Float = 0f
        private set
    var elapsedSeconds: Float = 0f
        private set
    var screenShakeRemaining: Float = 0f
        private set
    var invulnerableRemaining: Float = 0f
        private set
    var nitroPulsePhase: Float = 0f
        private set
    var lightningFlashAlpha: Float = 0f
        private set

    val trafficCars = mutableListOf<TrafficCar>()
    val pickups = mutableListOf<PickupItem>()
    val roadsideProps = mutableListOf<RoadsideProp>()
    val particles = mutableListOf<SparkParticle>()
    val rainDrops = mutableListOf<RainDrop>()

    private var nextEntityId: Long = 1L
    private var distanceScoreAccumulator: Float = 0f
    private var bonusScore: Int = 0
    private var trafficSpawnTimer: Float = 0.6f
    private var pickupSpawnTimer: Float = 1.4f
    private var policeSpawnTimer: Float = 11.5f
    private var propSpawnTimer: Float = 0f
    private var weatherCycleTimer: Float = 24f
    private var weatherBannerTimer: Float = 0f
    private var lightningTimer: Float = 7f
    private var lastOpenLane: Int = 1
    private var timeSinceLastLaneChange: Float = 99f

    init {
        seedInitialRoadsideProps()
        seedRainDrops()
    }

    val currentSkin: PlayerCarSkin
        get() = PlayerCarSkins[selectedSkinIndex.coerceIn(PlayerCarSkins.indices)]

    fun selectSkin(index: Int) {
        if (index in PlayerCarSkins.indices) {
            selectedSkinIndex = index
            frameTick++
        }
    }

    fun selectWeatherPreference(pref: WeatherPreference) {
        weatherPreference = pref
        activeWeather = resolveInitialWeather(pref)
        frameTick++
    }

    fun startNewGame() {
        trafficCars.clear()
        pickups.clear()
        particles.clear()
        floatingFeedbacks = emptyList()

        targetLane = 1
        playerLanePos = 1f
        playerTiltDeg = 0f
        roadScrollOffset = 0f
        elapsedSeconds = 0f
        distanceScoreAccumulator = 0f
        bonusScore = 0
        score = 0
        coins = 0
        nearMissCount = 0
        policeEvadedCount = 0
        isNewRecord = false
        hasShield = false
        nitroSecondsLeft = 0f
        magnetSecondsLeft = 0f
        policeAlertRemaining = 0f
        weatherBannerText = null
        weatherBannerTimer = 0f
        screenShakeRemaining = 0f
        invulnerableRemaining = 0f
        lightningFlashAlpha = 0f
        trafficSpawnTimer = 0.5f
        pickupSpawnTimer = 1.1f
        policeSpawnTimer = 11.0f
        weatherCycleTimer = 24f
        lightningTimer = 7f
        lastOpenLane = 1
        timeSinceLastLaneChange = 99f
        speedKmh = 90
        activeWeather = resolveInitialWeather(weatherPreference)

        seedInitialRoadsideProps()
        seedRainDrops()
        status = GameStatus.PLAYING
        frameTick++
    }

    fun togglePause() {
        status = when (status) {
            GameStatus.PLAYING -> GameStatus.PAUSED
            GameStatus.PAUSED -> GameStatus.PLAYING
            else -> status
        }
    }

    fun resumeGame() {
        if (status == GameStatus.PAUSED) {
            status = GameStatus.PLAYING
        }
    }

    fun returnToMenu() {
        trafficCars.clear()
        pickups.clear()
        particles.clear()
        floatingFeedbacks = emptyList()
        hasShield = false
        nitroSecondsLeft = 0f
        magnetSecondsLeft = 0f
        policeAlertRemaining = 0f
        weatherBannerText = null
        screenShakeRemaining = 0f
        invulnerableRemaining = 0f
        lightningFlashAlpha = 0f
        targetLane = 1
        playerLanePos = 1f
        playerTiltDeg = 0f
        activeWeather = resolveInitialWeather(weatherPreference)
        status = GameStatus.READY
        frameTick++
    }

    fun moveLeft() {
        if (status != GameStatus.PLAYING) return
        setTargetLane(targetLane - 1)
    }

    fun moveRight() {
        if (status != GameStatus.PLAYING) return
        setTargetLane(targetLane + 1)
    }

    /**
     * Maps filtered accelerometer X (positive = tilted left, negative = tilted right)
     * to 4 lanes with hysteresis so holding a tilt angle never causes jitter.
     */
    fun updateTiltInput(filteredTiltX: Float) {
        if (status != GameStatus.PLAYING) return
        val hysteresis = 0.38f
        val leftOuter = 2.15f
        val center = 0.0f
        val rightOuter = -2.15f

        val nextLane = when (targetLane) {
            0 -> if (filteredTiltX < leftOuter - hysteresis) 1 else 0
            1 -> when {
                filteredTiltX > leftOuter + hysteresis -> 0
                filteredTiltX < center - hysteresis -> 2
                else -> 1
            }
            2 -> when {
                filteredTiltX > center + hysteresis -> 1
                filteredTiltX < rightOuter - hysteresis -> 3
                else -> 2
            }
            else -> if (filteredTiltX > rightOuter + hysteresis) 2 else 3
        }
        if (nextLane != targetLane) {
            setTargetLane(nextLane)
        }
    }

    private fun setTargetLane(lane: Int) {
        val clamped = lane.coerceIn(0, laneCount - 1)
        if (clamped != targetLane) {
            targetLane = clamped
            timeSinceLastLaneChange = 0f
            onGameEvent(GameHapticEvent.LANE_CHANGE)
        }
    }

    fun update(rawDt: Float) {
        val dt = rawDt.coerceIn(0f, 0.05f)

        if (status == GameStatus.READY) {
            // Gentle idle road scroll & weather preview on title screen
            elapsedSeconds += dt
            roadScrollOffset = (roadScrollOffset + dt * 0.45f) % 1f
            updateRoadsideProps(dt, roadSpeed = 0.45f)
            updateWeatherEffects(dt)
            frameTick++
            return
        }

        if (status == GameStatus.GAME_OVER) {
            if (screenShakeRemaining > 0f) {
                screenShakeRemaining = (screenShakeRemaining - dt).coerceAtLeast(0f)
            }
            updateWeatherEffects(dt)
            updateParticles(dt)
            updateFloatingFeedbacks(dt)
            frameTick++
            return
        }

        if (status != GameStatus.PLAYING) return

        elapsedSeconds += dt
        timeSinceLastLaneChange += dt
        nitroPulsePhase += dt * 10f

        if (screenShakeRemaining > 0f) {
            screenShakeRemaining = (screenShakeRemaining - dt).coerceAtLeast(0f)
        }
        if (invulnerableRemaining > 0f) {
            invulnerableRemaining = (invulnerableRemaining - dt).coerceAtLeast(0f)
        }
        if (nitroSecondsLeft > 0f) {
            nitroSecondsLeft = (nitroSecondsLeft - dt).coerceAtLeast(0f)
        }
        if (magnetSecondsLeft > 0f) {
            magnetSecondsLeft = (magnetSecondsLeft - dt).coerceAtLeast(0f)
        }
        if (policeAlertRemaining > 0f) {
            policeAlertRemaining = (policeAlertRemaining - dt).coerceAtLeast(0f)
        }
        if (weatherBannerTimer > 0f) {
            weatherBannerTimer = (weatherBannerTimer - dt).coerceAtLeast(0f)
            if (weatherBannerTimer == 0f) {
                weatherBannerText = null
            }
        }

        // Dynamic weather cycling when AUTO is selected
        if (weatherPreference == WeatherPreference.AUTO) {
            weatherCycleTimer -= dt
            if (weatherCycleTimer <= 0f) {
                weatherCycleTimer = 24f
                activeWeather = when (activeWeather) {
                    WeatherMode.DAY -> WeatherMode.NIGHT
                    WeatherMode.NIGHT -> WeatherMode.RAIN
                    WeatherMode.RAIN -> WeatherMode.DAY
                }
                weatherBannerText = when (activeWeather) {
                    WeatherMode.DAY -> "☀ 天气放晴"
                    WeatherMode.NIGHT -> "🌙 进入黑夜模式"
                    WeatherMode.RAIN -> "🌧 暴雨来袭"
                }
                weatherBannerTimer = 2.8f
            }
        }
        updateWeatherEffects(dt)

        val isNitroActive = nitroSecondsLeft > 0f

        // Smooth difficulty ramp: road speed in normalized screen-heights per second
        val baseRoadSpeed = (0.72f + elapsedSeconds * 0.014f).coerceAtMost(1.55f)
        val effectiveRoadSpeed = if (isNitroActive) baseRoadSpeed * 1.55f else baseRoadSpeed

        speedKmh = (effectiveRoadSpeed * 135f).toInt()
        roadScrollOffset = (roadScrollOffset + effectiveRoadSpeed * dt) % 1f

        // Smooth lane interpolation + steering tilt
        val laneDiff = targetLane - playerLanePos
        val steerSpeed = 14f
        val step = laneDiff * (steerSpeed * dt).coerceAtMost(1f)
        playerLanePos = if (abs(laneDiff) < 0.005f) targetLane.toFloat() else playerLanePos + step
        playerTiltDeg = (laneDiff * 22f).coerceIn(-16f, 16f)

        // Score accumulation (double during Nitro)
        val scoreRate = if (isNitroActive) 32f else 14f
        distanceScoreAccumulator += effectiveRoadSpeed * scoreRate * dt
        val newScore = distanceScoreAccumulator.toInt() + bonusScore
        if (newScore != score) {
            score = newScore
            if (score > bestScore) {
                bestScore = score
                isNewRecord = true
            }
        }

        // Nitro exhaust particles
        if (isNitroActive && Random.nextFloat() < 0.65f) {
            spawnNitroFlameParticle()
        }

        // Spawn & update roadside scenery
        updateRoadsideProps(dt, effectiveRoadSpeed)

        // Police chase spawner
        policeSpawnTimer -= dt
        if (policeSpawnTimer <= 0f) {
            if (trySpawnPoliceInterceptor()) {
                policeSpawnTimer = Random.nextFloat() * 6f + 14f
            } else {
                policeSpawnTimer = 1.5f
            }
        }

        // Spawn & update traffic
        trafficSpawnTimer -= dt
        if (trafficSpawnTimer <= 0f) {
            spawnTrafficWave()
            val minInterval = (0.48f).coerceAtLeast(1.12f - elapsedSeconds * 0.011f)
            val maxInterval = minInterval + 0.25f
            val interval = Random.nextFloat() * (maxInterval - minInterval) + minInterval
            trafficSpawnTimer = if (isNitroActive) interval * 0.72f else interval
        }
        updateTrafficAndCheckCollisions(dt, effectiveRoadSpeed, isNitroActive)

        // Spawn & update pickups
        pickupSpawnTimer -= dt
        if (pickupSpawnTimer <= 0f) {
            spawnPickup()
            pickupSpawnTimer = Random.nextFloat() * 1.05f + 0.85f
        }
        updatePickups(dt, effectiveRoadSpeed)

        // Update visual effects
        updateParticles(dt)
        updateFloatingFeedbacks(dt)

        frameTick++
    }

    private fun resolveInitialWeather(pref: WeatherPreference): WeatherMode = when (pref) {
        WeatherPreference.AUTO, WeatherPreference.DAY -> WeatherMode.DAY
        WeatherPreference.NIGHT -> WeatherMode.NIGHT
        WeatherPreference.RAIN -> WeatherMode.RAIN
    }

    private fun seedRainDrops() {
        rainDrops.clear()
        repeat(46) {
            rainDrops.add(
                RainDrop(
                    x = Random.nextFloat(),
                    y = Random.nextFloat(),
                    length = Random.nextFloat() * 0.035f + 0.028f,
                    speed = Random.nextFloat() * 0.65f + 1.55f
                )
            )
        }
    }

    private fun updateWeatherEffects(dt: Float) {
        if (lightningFlashAlpha > 0f) {
            lightningFlashAlpha = (lightningFlashAlpha - dt * 2.4f).coerceAtLeast(0f)
        }
        if (activeWeather != WeatherMode.RAIN) return

        for (drop in rainDrops) {
            drop.y += drop.speed * dt
            drop.x -= drop.speed * 0.14f * dt
            if (drop.y > 1.05f || drop.x < -0.05f) {
                drop.y = -Random.nextFloat() * 0.15f
                drop.x = Random.nextFloat() * 1.15f
            }
        }

        lightningTimer -= dt
        if (lightningTimer <= 0f) {
            lightningFlashAlpha = 0.28f
            lightningTimer = Random.nextFloat() * 8f + 6.5f
        }
    }

    private fun seedInitialRoadsideProps() {
        roadsideProps.clear()
        val steps = 7
        for (i in 0 until steps) {
            val y = i.toFloat() / steps
            roadsideProps.add(
                RoadsideProp(
                    id = nextEntityId++,
                    isLeft = true,
                    y = y,
                    kind = randomPropKind(),
                    offsetRatio = Random.nextFloat() * 0.45f + 0.22f
                )
            )
            roadsideProps.add(
                RoadsideProp(
                    id = nextEntityId++,
                    isLeft = false,
                    y = (y + 0.07f) % 1f,
                    kind = randomPropKind(),
                    offsetRatio = Random.nextFloat() * 0.45f + 0.22f
                )
            )
        }
    }

    private fun randomPropKind(): PropKind {
        val roll = Random.nextFloat()
        return when {
            roll < 0.46f -> PropKind.TREE
            roll < 0.80f -> PropKind.LAMP
            else -> PropKind.BUSH
        }
    }

    private fun updateRoadsideProps(dt: Float, roadSpeed: Float) {
        val iter = roadsideProps.iterator()
        while (iter.hasNext()) {
            val prop = iter.next()
            prop.y += roadSpeed * dt
            if (prop.y > 1.15f) {
                iter.remove()
            }
        }
        propSpawnTimer -= dt * roadSpeed
        if (propSpawnTimer <= 0f) {
            roadsideProps.add(
                RoadsideProp(
                    id = nextEntityId++,
                    isLeft = true,
                    y = -0.1f,
                    kind = randomPropKind(),
                    offsetRatio = Random.nextFloat() * 0.45f + 0.22f
                )
            )
            roadsideProps.add(
                RoadsideProp(
                    id = nextEntityId++,
                    isLeft = false,
                    y = -0.1f - Random.nextFloat() * 0.08f,
                    kind = randomPropKind(),
                    offsetRatio = Random.nextFloat() * 0.45f + 0.22f
                )
            )
            propSpawnTimer = 0.16f
        }
    }

    private fun trySpawnPoliceInterceptor(): Boolean {
        // Avoid overlapping active police interceptors
        if (trafficCars.any { it.type == TrafficType.POLICE }) return false

        val clearLanes = (0 until laneCount).filter { lane ->
            isLaneClearNearTop(lane, minClearanceY = 0.34f)
        }
        if (clearLanes.size < 2) return false

        // Prefer spawning near the player's current lane for exciting pursuit
        val chosenLane = clearLanes.minByOrNull { abs(it - targetLane) } ?: clearLanes.random()
        trafficCars.add(
            TrafficCar(
                id = nextEntityId++,
                lane = chosenLane,
                y = -0.18f,
                type = TrafficType.POLICE
            )
        )
        policeAlertRemaining = 2.6f
        onGameEvent(GameHapticEvent.POLICE_SIREN)
        return true
    }

    private fun spawnTrafficWave() {
        val candidateOpenLanes = (0 until laneCount).filter { abs(it - lastOpenLane) <= 2 }
        val guaranteedOpenLane = candidateOpenLanes.random()
        lastOpenLane = guaranteedOpenLane

        val maxCarsInWave = when {
            elapsedSeconds < 8f -> 1
            elapsedSeconds < 22f -> 2
            else -> 3
        }
        val desiredCount = if (maxCarsInWave == 1) {
            1
        } else {
            val roll = Random.nextFloat()
            when {
                maxCarsInWave >= 3 && roll < 0.26f -> 3
                roll < 0.70f -> 2
                else -> 1
            }
        }

        val availableLanes = (0 until laneCount)
            .filter { lane ->
                lane != guaranteedOpenLane && isLaneClearNearTop(lane, minClearanceY = 0.26f)
            }
            .shuffled()

        val chosenLanes = availableLanes.take(desiredCount)
        for (lane in chosenLanes) {
            val type = pickTrafficType()
            val staggerY = -0.16f - Random.nextFloat() * 0.06f
            trafficCars.add(
                TrafficCar(
                    id = nextEntityId++,
                    lane = lane,
                    y = staggerY,
                    type = type
                )
            )
        }
    }

    private fun pickTrafficType(): TrafficType {
        val roll = Random.nextFloat()
        return when {
            roll < 0.38f -> TrafficType.SEDAN
            roll < 0.65f -> TrafficType.TAXI
            roll < 0.85f -> TrafficType.SPORT
            else -> TrafficType.TRUCK
        }
    }

    private fun isLaneClearNearTop(lane: Int, minClearanceY: Float): Boolean {
        return trafficCars.none { car ->
            (car.lane == lane || car.targetLane == lane) && car.y < minClearanceY
        }
    }

    private fun spawnPickup() {
        val safeLanes = (0 until laneCount).filter { lane ->
            isLaneClearNearTop(lane, minClearanceY = 0.22f) &&
                pickups.none { it.lane == lane && it.y < 0.22f }
        }
        if (safeLanes.isEmpty()) return

        val lane = safeLanes.random()
        val roll = Random.nextFloat()
        when {
            !hasShield && roll < 0.12f -> {
                pickups.add(PickupItem(nextEntityId++, lane, -0.08f, PickupType.SHIELD))
            }
            nitroSecondsLeft <= 0f && roll < 0.22f -> {
                pickups.add(PickupItem(nextEntityId++, lane, -0.08f, PickupType.NITRO))
            }
            magnetSecondsLeft <= 0f && roll < 0.33f -> {
                pickups.add(PickupItem(nextEntityId++, lane, -0.08f, PickupType.MAGNET))
            }
            else -> {
                val coinCount = if (Random.nextFloat() < 0.58f) 3 else 1
                for (i in 0 until coinCount) {
                    pickups.add(
                        PickupItem(
                            id = nextEntityId++,
                            lane = lane,
                            y = -0.08f - i * 0.075f,
                            type = PickupType.COIN
                        )
                    )
                }
            }
        }
    }

    private fun updateTrafficAndCheckCollisions(
        dt: Float,
        effectiveRoadSpeed: Float,
        isNitroActive: Boolean
    ) {
        val iter = trafficCars.iterator()
        while (iter.hasNext()) {
            val car = iter.next()
            val carSpeed = effectiveRoadSpeed * car.type.relativeSpeedMultiplier
            car.y += carSpeed * dt

            // Police interceptor telegraphed lane-weave logic
            if (car.type == TrafficType.POLICE) {
                updatePoliceBehavior(car, dt)
            }

            // Smooth horizontal interpolation for lane-switching vehicles
            val horizDiff = car.targetLane - car.lanePos
            if (abs(horizDiff) > 0.005f) {
                car.lanePos += horizDiff * (7.5f * dt).coerceAtMost(1f)
            } else {
                car.lanePos = car.targetLane.toFloat()
            }

            // Keep same-lane traffic from overlapping each other
            val carAhead = trafficCars.firstOrNull { other ->
                other.id != car.id &&
                    abs(other.lanePos - car.lanePos) < 0.65f &&
                    other.y > car.y
            }
            if (carAhead != null) {
                val minGap = (car.type.heightNormalized + carAhead.type.heightNormalized) * 0.5f + 0.06f
                if (carAhead.y - car.y < minGap) {
                    car.y = carAhead.y - minGap
                }
            }

            if (car.y > 1.22f) {
                iter.remove()
                continue
            }

            // Forgiving AABB collision in lane-space & normalized screen-height
            val laneDistance = abs(car.lanePos - playerLanePos)
            val combinedHalfWidthLanes = (playerWidthFactor + car.type.widthFactor) * 0.37f
            val combinedHalfHeight = (playerHeightNormalized + car.type.heightNormalized) * 0.41f
            val verticalDistance = abs(car.y - playerY)

            if (laneDistance < combinedHalfWidthLanes && verticalDistance < combinedHalfHeight) {
                if (isNitroActive) {
                    bonusScore += 100
                    spawnBurstParticles(car.lanePos, car.y, Color(0xFF00E5FF), count = 14)
                    addFloatingFeedback("+100 氮气撞飞!", car.lanePos, car.y, Color(0xFF40C4FF))
                    onGameEvent(GameHapticEvent.NEAR_MISS)
                    iter.remove()
                    continue
                } else if (invulnerableRemaining > 0f) {
                    continue
                } else if (hasShield) {
                    hasShield = false
                    invulnerableRemaining = 1.2f
                    screenShakeRemaining = 0.24f
                    spawnBurstParticles(playerLanePos, playerY, Color(0xFF26C6DA), count = 18)
                    addFloatingFeedback("护盾抵挡!", playerLanePos, playerY - 0.08f, Color(0xFF80DEEA))
                    onGameEvent(GameHapticEvent.SHIELD_BREAK)
                    iter.remove()
                    continue
                } else {
                    triggerGameOver()
                    return
                }
            }

            // Reward safely passing a Police Interceptor
            if (car.type == TrafficType.POLICE && !car.policeEvadedAwarded && car.y > playerY + 0.06f) {
                car.policeEvadedAwarded = true
                policeEvadedCount++
                bonusScore += 120
                addFloatingFeedback("+120 甩开警车!", playerLanePos, playerY - 0.09f, Color(0xFF82B1FF))
                onGameEvent(GameHapticEvent.NEAR_MISS)
            } else if (!car.nearMissAwarded && car.y > playerY + 0.03f) {
                car.nearMissAwarded = true
                val adjacent = laneDistance in 0.65f..1.25f
                if (adjacent && (timeSinceLastLaneChange < 0.85f || speedKmh >= 135)) {
                    nearMissCount++
                    bonusScore += 50
                    addFloatingFeedback("+50 极限超车!", playerLanePos, playerY - 0.09f, Color(0xFFFFD54F))
                    onGameEvent(GameHapticEvent.NEAR_MISS)
                }
            }
        }
    }

    private fun updatePoliceBehavior(car: TrafficCar, dt: Float) {
        if (car.pendingSwitchLane != null) {
            car.switchWarningTimer -= dt
            if (car.switchWarningTimer <= 0f) {
                val dest = car.pendingSwitchLane!!
                car.pendingSwitchLane = null
                car.targetLane = dest
                car.lane = dest
                car.hasSwitchedLane = true
            }
            return
        }

        // Telegraph one fair lane-change toward the player while still high enough to react
        if (!car.hasSwitchedLane && car.y in 0.14f..0.38f && car.lane != targetLane) {
            val stepDir = sign((targetLane - car.lane).toFloat()).toInt()
            val candidateLane = (car.lane + stepDir).coerceIn(0, laneCount - 1)
            val laneClear = trafficCars.none { other ->
                other.id != car.id &&
                    (other.lane == candidateLane || other.targetLane == candidateLane) &&
                    abs(other.y - car.y) < 0.25f
            }
            // Ensure at least one lane in this horizontal band remains open
            val occupiedLanesInBand = trafficCars
                .filter { other -> other.id != car.id && abs(other.y - car.y) < 0.24f }
                .map { it.targetLane }
                .toMutableSet()
            occupiedLanesInBand.add(candidateLane)

            if (laneClear && occupiedLanesInBand.size < laneCount) {
                car.pendingSwitchLane = candidateLane
                car.switchWarningTimer = 0.55f
            }
        }
    }

    private fun updatePickups(dt: Float, effectiveRoadSpeed: Float) {
        val isMagnetActive = magnetSecondsLeft > 0f
        val iter = pickups.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            item.y += effectiveRoadSpeed * 0.82f * dt

            // Magnet smoothly pulls coins across all lanes directly to the player's car
            if (isMagnetActive && item.type == PickupType.COIN) {
                val dy = playerY - item.y
                if (abs(dy) < 0.44f) {
                    val pullRate = (11f * dt).coerceAtMost(1f)
                    item.lanePos += (playerLanePos - item.lanePos) * pullRate
                    item.y += dy * (pullRate * 0.72f)
                }
            }

            if (item.y > 1.15f) {
                iter.remove()
                continue
            }

            val laneDist = abs(item.lanePos - playerLanePos)
            val yDist = abs(item.y - playerY)
            if (laneDist < 0.54f && yDist < 0.085f) {
                when (item.type) {
                    PickupType.COIN -> {
                        coins++
                        bonusScore += 20
                        spawnBurstParticles(item.lanePos, item.y, Color(0xFFFFD54F), count = 7)
                        addFloatingFeedback("+20", item.lanePos, item.y - 0.04f, Color(0xFFFFE082))
                        onGameEvent(GameHapticEvent.COIN)
                    }
                    PickupType.SHIELD -> {
                        hasShield = true
                        bonusScore += 30
                        spawnBurstParticles(item.lanePos, item.y, Color(0xFF26C6DA), count = 12)
                        addFloatingFeedback("护盾激活!", playerLanePos, playerY - 0.08f, Color(0xFF80DEEA))
                        onGameEvent(GameHapticEvent.POWERUP)
                    }
                    PickupType.NITRO -> {
                        nitroSecondsLeft = 3.6f
                        bonusScore += 40
                        spawnBurstParticles(item.lanePos, item.y, Color(0xFFFF7043), count = 14)
                        addFloatingFeedback("氮气加速!", playerLanePos, playerY - 0.08f, Color(0xFFFFAB40))
                        onGameEvent(GameHapticEvent.POWERUP)
                    }
                    PickupType.MAGNET -> {
                        magnetSecondsLeft = 6.5f
                        bonusScore += 30
                        spawnBurstParticles(item.lanePos, item.y, Color(0xFFE040FB), count = 14)
                        addFloatingFeedback("金币磁铁!", playerLanePos, playerY - 0.08f, Color(0xFFEA80FC))
                        onGameEvent(GameHapticEvent.POWERUP)
                    }
                }
                iter.remove()
            }
        }
    }

    private fun triggerGameOver() {
        status = GameStatus.GAME_OVER
        screenShakeRemaining = 0.35f
        spawnBurstParticles(playerLanePos, playerY, Color(0xFFFF5252), count = 24)
        spawnBurstParticles(playerLanePos, playerY, Color(0xFFFFD740), count = 14)
        onGameEvent(GameHapticEvent.CRASH)
        if (score >= bestScore && score > 0) {
            bestScore = score
            onBestScoreChanged(bestScore)
        }
    }

    private fun spawnNitroFlameParticle() {
        val jitter = (Random.nextFloat() - 0.5f) * 0.16f
        val color = if (Random.nextBoolean()) Color(0xFF00E5FF) else Color(0xFFFFAB40)
        particles.add(
            SparkParticle(
                x = playerLanePos + jitter,
                y = playerY + playerHeightNormalized * 0.5f,
                vx = (Random.nextFloat() - 0.5f) * 0.35f,
                vy = 0.45f + Random.nextFloat() * 0.35f,
                color = color,
                radius = Random.nextFloat() * 5f + 4f,
                life = 0.25f,
                maxLife = 0.25f
            )
        )
    }

    private fun spawnBurstParticles(lanePos: Float, y: Float, color: Color, count: Int) {
        repeat(count) {
            val angle = Random.nextFloat() * (2f * Math.PI.toFloat())
            val speed = Random.nextFloat() * 1.4f + 0.4f
            val life = Random.nextFloat() * 0.35f + 0.22f
            particles.add(
                SparkParticle(
                    x = lanePos,
                    y = y,
                    vx = cos(angle) * speed * 0.9f,
                    vy = sin(angle) * speed * 0.28f,
                    color = color,
                    radius = Random.nextFloat() * 6f + 3f,
                    life = life,
                    maxLife = life
                )
            )
        }
    }

    private fun updateParticles(dt: Float) {
        val iter = particles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            p.life -= dt
            if (p.life <= 0f) {
                iter.remove()
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
            }
        }
    }

    private fun addFloatingFeedback(text: String, lanePos: Float, y: Float, color: Color) {
        val updated = floatingFeedbacks.toMutableList()
        if (updated.size >= 6) {
            updated.removeAt(0)
        }
        updated.add(
            FloatingFeedback(
                id = nextEntityId++,
                text = text,
                lanePos = lanePos,
                yNormalized = y,
                color = color,
                life = 1f
            )
        )
        floatingFeedbacks = updated
    }

    private fun updateFloatingFeedbacks(dt: Float) {
        if (floatingFeedbacks.isEmpty()) return
        val updated = floatingFeedbacks.mapNotNull { fb ->
            val nextLife = fb.life - dt * 1.35f
            if (nextLife <= 0f) {
                null
            } else {
                fb.copy(
                    yNormalized = fb.yNormalized - dt * 0.11f,
                    life = nextLife
                )
            }
        }
        floatingFeedbacks = updated
    }
}
