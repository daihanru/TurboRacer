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
import kotlin.math.sin
import kotlin.random.Random

class DrivingGameEngine(
    initialBestScore: Int = 0,
    private val onHapticEvent: (GameHapticEvent) -> Unit = {},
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
    var speedKmh by mutableIntStateOf(90)
        private set
    var hasShield by mutableStateOf(false)
        private set
    var nitroSecondsLeft by mutableFloatStateOf(0f)
        private set
    var selectedSkinIndex by mutableIntStateOf(0)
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

    val trafficCars = mutableListOf<TrafficCar>()
    val pickups = mutableListOf<PickupItem>()
    val roadsideProps = mutableListOf<RoadsideProp>()
    val particles = mutableListOf<SparkParticle>()

    private var nextEntityId: Long = 1L
    private var distanceScoreAccumulator: Float = 0f
    private var bonusScore: Int = 0
    private var trafficSpawnTimer: Float = 0.6f
    private var pickupSpawnTimer: Float = 1.4f
    private var propSpawnTimer: Float = 0f
    private var lastOpenLane: Int = 1
    private var timeSinceLastLaneChange: Float = 99f

    init {
        seedInitialRoadsideProps()
    }

    val currentSkin: PlayerCarSkin
        get() = PlayerCarSkins[selectedSkinIndex.coerceIn(PlayerCarSkins.indices)]

    fun selectSkin(index: Int) {
        if (index in PlayerCarSkins.indices) {
            selectedSkinIndex = index
            frameTick++
        }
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
        isNewRecord = false
        hasShield = false
        nitroSecondsLeft = 0f
        screenShakeRemaining = 0f
        invulnerableRemaining = 0f
        trafficSpawnTimer = 0.5f
        pickupSpawnTimer = 1.2f
        lastOpenLane = 1
        timeSinceLastLaneChange = 99f
        speedKmh = 90

        seedInitialRoadsideProps()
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
        screenShakeRemaining = 0f
        invulnerableRemaining = 0f
        targetLane = 1
        playerLanePos = 1f
        playerTiltDeg = 0f
        status = GameStatus.READY
        frameTick++
    }

    fun moveLeft() {
        if (status != GameStatus.PLAYING) return
        if (targetLane > 0) {
            targetLane--
            timeSinceLastLaneChange = 0f
            onHapticEvent(GameHapticEvent.LANE_CHANGE)
        }
    }

    fun moveRight() {
        if (status != GameStatus.PLAYING) return
        if (targetLane < laneCount - 1) {
            targetLane++
            timeSinceLastLaneChange = 0f
            onHapticEvent(GameHapticEvent.LANE_CHANGE)
        }
    }

    fun update(rawDt: Float) {
        val dt = rawDt.coerceIn(0f, 0.05f)

        if (status == GameStatus.READY) {
            // Gentle idle road scroll on title screen
            roadScrollOffset = (roadScrollOffset + dt * 0.45f) % 1f
            updateRoadsideProps(dt, roadSpeed = 0.45f)
            frameTick++
            return
        }

        if (status == GameStatus.GAME_OVER) {
            // Keep crash particles and screen shake animating smoothly
            if (screenShakeRemaining > 0f) {
                screenShakeRemaining = (screenShakeRemaining - dt).coerceAtLeast(0f)
            }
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

        // Spawn & update traffic
        trafficSpawnTimer -= dt
        if (trafficSpawnTimer <= 0f) {
            spawnTrafficWave()
            val minInterval = (0.48f).coerceAtLeast(1.12f - elapsedSeconds * 0.011f)
            val maxInterval = (minInterval + 0.25f)
            val interval = Random.nextFloat() * (maxInterval - minInterval) + minInterval
            trafficSpawnTimer = if (isNitroActive) interval * 0.72f else interval
        }
        updateTrafficAndCheckCollisions(dt, effectiveRoadSpeed, isNitroActive)

        // Spawn & update pickups
        pickupSpawnTimer -= dt
        if (pickupSpawnTimer <= 0f) {
            spawnPickup()
            pickupSpawnTimer = Random.nextFloat() * 1.1f + 0.9f
        }
        updatePickups(dt, effectiveRoadSpeed)

        // Update visual effects
        updateParticles(dt)
        updateFloatingFeedbacks(dt)

        frameTick++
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
            roll < 0.52f -> PropKind.TREE
            roll < 0.78f -> PropKind.LAMP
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

    private fun spawnTrafficWave() {
        // Choose a guaranteed open lane reachable from previous open lane
        val candidateOpenLanes = (0 until laneCount).filter { abs(it - lastOpenLane) <= 2 }
        val guaranteedOpenLane = candidateOpenLanes.random()
        lastOpenLane = guaranteedOpenLane

        // Determine how many cars to spawn based on elapsed time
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
                maxCarsInWave >= 3 && roll < 0.28f -> 3
                roll < 0.72f -> 2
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
        return trafficCars.none { car -> car.lane == lane && car.y < minClearanceY }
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
            !hasShield && roll < 0.13f -> {
                pickups.add(PickupItem(nextEntityId++, lane, -0.08f, PickupType.SHIELD))
            }
            nitroSecondsLeft <= 0f && roll < 0.24f -> {
                pickups.add(PickupItem(nextEntityId++, lane, -0.08f, PickupType.NITRO))
            }
            else -> {
                // Spawn a satisfying mini-line of 1 to 3 coins
                val coinCount = if (Random.nextFloat() < 0.55f) 3 else 1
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

            // Keep same-lane traffic from overlapping each other
            val carAhead = trafficCars.firstOrNull { other ->
                other.id != car.id && other.lane == car.lane && other.y > car.y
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
            val laneDistance = abs(car.lane - playerLanePos)
            val combinedHalfWidthLanes = (playerWidthFactor + car.type.widthFactor) * 0.37f
            val combinedHalfHeight = (playerHeightNormalized + car.type.heightNormalized) * 0.41f
            val verticalDistance = abs(car.y - playerY)

            if (laneDistance < combinedHalfWidthLanes && verticalDistance < combinedHalfHeight) {
                if (isNitroActive) {
                    // Nitro smashes right through traffic for bonus points!
                    bonusScore += 100
                    spawnBurstParticles(car.lane.toFloat(), car.y, Color(0xFF00E5FF), count = 14)
                    addFloatingFeedback("+100 氮气撞飞!", car.lane.toFloat(), car.y, Color(0xFF40C4FF))
                    onHapticEvent(GameHapticEvent.NEAR_MISS)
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
                    onHapticEvent(GameHapticEvent.SHIELD_BREAK)
                    iter.remove()
                    continue
                } else {
                    triggerGameOver()
                    return
                }
            }

            // Near Miss reward: passing closely in an adjacent lane
            if (!car.nearMissAwarded && car.y > playerY + 0.03f) {
                car.nearMissAwarded = true
                val adjacent = laneDistance in 0.65f..1.25f
                if (adjacent && (timeSinceLastLaneChange < 0.85f || speedKmh >= 135)) {
                    nearMissCount++
                    bonusScore += 50
                    addFloatingFeedback("+50 极限超车!", playerLanePos, playerY - 0.09f, Color(0xFFFFD54F))
                    onHapticEvent(GameHapticEvent.NEAR_MISS)
                }
            }
        }
    }

    private fun updatePickups(dt: Float, effectiveRoadSpeed: Float) {
        val iter = pickups.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            item.y += effectiveRoadSpeed * 0.82f * dt
            if (item.y > 1.15f) {
                iter.remove()
                continue
            }

            val laneDist = abs(item.lane - playerLanePos)
            val yDist = abs(item.y - playerY)
            if (laneDist < 0.52f && yDist < 0.08f) {
                when (item.type) {
                    PickupType.COIN -> {
                        coins++
                        bonusScore += 20
                        spawnBurstParticles(item.lane.toFloat(), item.y, Color(0xFFFFD54F), count = 7)
                        addFloatingFeedback("+20", item.lane.toFloat(), item.y - 0.04f, Color(0xFFFFE082))
                        onHapticEvent(GameHapticEvent.COIN)
                    }
                    PickupType.SHIELD -> {
                        hasShield = true
                        bonusScore += 30
                        spawnBurstParticles(item.lane.toFloat(), item.y, Color(0xFF26C6DA), count = 12)
                        addFloatingFeedback("护盾激活!", playerLanePos, playerY - 0.08f, Color(0xFF80DEEA))
                        onHapticEvent(GameHapticEvent.POWERUP)
                    }
                    PickupType.NITRO -> {
                        nitroSecondsLeft = 3.6f
                        bonusScore += 40
                        spawnBurstParticles(item.lane.toFloat(), item.y, Color(0xFFFF7043), count = 14)
                        addFloatingFeedback("氮气加速!", playerLanePos, playerY - 0.08f, Color(0xFFFFAB40))
                        onHapticEvent(GameHapticEvent.POWERUP)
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
        onHapticEvent(GameHapticEvent.CRASH)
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
