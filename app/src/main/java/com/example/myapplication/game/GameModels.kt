package com.example.myapplication.game

import androidx.compose.ui.graphics.Color

enum class GameStatus {
    READY,
    PLAYING,
    PAUSED,
    GAME_OVER
}

enum class WeatherMode(val label: String) {
    DAY("晴天"),
    NIGHT("黑夜"),
    RAIN("暴雨")
}

enum class WeatherPreference(val label: String) {
    AUTO("动态天气"),
    DAY("晴天"),
    NIGHT("黑夜"),
    RAIN("暴雨")
}

enum class TrafficType(
    val bodyColor: Color,
    val accentColor: Color,
    val heightNormalized: Float,
    val widthFactor: Float,
    val relativeSpeedMultiplier: Float
) {
    SEDAN(
        bodyColor = Color(0xFF42A5F5),
        accentColor = Color(0xFF1E88E5),
        heightNormalized = 0.105f,
        widthFactor = 0.56f,
        relativeSpeedMultiplier = 0.62f
    ),
    TAXI(
        bodyColor = Color(0xFFFFCA28),
        accentColor = Color(0xFFF57F17),
        heightNormalized = 0.105f,
        widthFactor = 0.56f,
        relativeSpeedMultiplier = 0.58f
    ),
    SPORT(
        bodyColor = Color(0xFFAB47BC),
        accentColor = Color(0xFF7B1FA2),
        heightNormalized = 0.112f,
        widthFactor = 0.58f,
        relativeSpeedMultiplier = 0.52f
    ),
    TRUCK(
        bodyColor = Color(0xFF78909C),
        accentColor = Color(0xFFECEFF1),
        heightNormalized = 0.155f,
        widthFactor = 0.64f,
        relativeSpeedMultiplier = 0.72f
    ),
    POLICE(
        bodyColor = Color(0xFF1A1F2B),
        accentColor = Color(0xFFF5F7FA),
        heightNormalized = 0.114f,
        widthFactor = 0.58f,
        relativeSpeedMultiplier = 0.54f
    )
}

enum class PickupType {
    COIN,
    SHIELD,
    NITRO,
    MAGNET
}

enum class PropKind {
    TREE,
    LAMP,
    BUSH
}

enum class GameHapticEvent {
    LANE_CHANGE,
    COIN,
    NEAR_MISS,
    POWERUP,
    SHIELD_BREAK,
    CRASH,
    POLICE_SIREN
}

data class PlayerCarSkin(
    val name: String,
    val bodyColor: Color,
    val stripeColor: Color,
    val accentColor: Color
)

val PlayerCarSkins = listOf(
    PlayerCarSkin(
        name = "烈焰红",
        bodyColor = Color(0xFFE53935),
        stripeColor = Color(0xFFFFFFFF),
        accentColor = Color(0xFFB71C1C)
    ),
    PlayerCarSkin(
        name = "极光蓝",
        bodyColor = Color(0xFF00ACC1),
        stripeColor = Color(0xFFE0F7FA),
        accentColor = Color(0xFF006064)
    ),
    PlayerCarSkin(
        name = "闪电黄",
        bodyColor = Color(0xFFFFB300),
        stripeColor = Color(0xFF212121),
        accentColor = Color(0xFFE65100)
    ),
    PlayerCarSkin(
        name = "疾风绿",
        bodyColor = Color(0xFF43A047),
        stripeColor = Color(0xFFCCFF90),
        accentColor = Color(0xFF1B5E20)
    )
)

class TrafficCar(
    val id: Long,
    var lane: Int,
    var y: Float,
    val type: TrafficType,
    var nearMissAwarded: Boolean = false,
    var lanePos: Float = lane.toFloat(),
    var targetLane: Int = lane,
    var pendingSwitchLane: Int? = null,
    var switchWarningTimer: Float = 0f,
    var hasSwitchedLane: Boolean = false,
    var policeEvadedAwarded: Boolean = false
)

class PickupItem(
    val id: Long,
    val lane: Int,
    var y: Float,
    val type: PickupType,
    var lanePos: Float = lane.toFloat()
)

class RoadsideProp(
    val id: Long,
    val isLeft: Boolean,
    var y: Float,
    val kind: PropKind,
    val offsetRatio: Float
)

class RainDrop(
    var x: Float,
    var y: Float,
    val length: Float,
    val speed: Float
)

class SparkParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val color: Color,
    val radius: Float,
    var life: Float,
    val maxLife: Float
)

data class FloatingFeedback(
    val id: Long,
    val text: String,
    val lanePos: Float,
    val yNormalized: Float,
    val color: Color,
    val life: Float
)
