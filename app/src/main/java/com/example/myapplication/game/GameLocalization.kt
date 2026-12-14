package com.example.myapplication.game

import java.util.Locale

enum class GameLanguage {
    ZH,
    EN;

    fun toggled(): GameLanguage = if (this == ZH) EN else ZH
}

fun defaultGameLanguage(): GameLanguage {
    return if (Locale.getDefault().language.equals("zh", ignoreCase = true)) {
        GameLanguage.ZH
    } else {
        GameLanguage.EN
    }
}

enum class FeedbackKind {
    COIN,
    SHIELD_ON,
    NITRO_ON,
    MAGNET_ON,
    SHIELD_SAVED,
    NITRO_SMASH,
    NEAR_MISS,
    POLICE_EVADED
}

data class GameStrings(
    val subtitle: String,
    val bestScoreBanner: (Int) -> String,
    val bestShort: (Int) -> String,
    val startButton: String,
    val hintTiltActive: String,
    val hintTouchActive: String,
    val hintTiltBottom: String,
    val hintTapLeft: String,
    val hintTapRight: String,
    val soundOn: String,
    val soundOff: String,
    val tiltUnsupported: String,
    val tiltOn: String,
    val tiltOnShort: String,
    val touchMode: String,
    val languageToggle: String,
    val shieldHud: String,
    val nitroHud: String,
    val magnetHud: String,
    val policeAlert: String,
    val weatherBannerDay: String,
    val weatherBannerNight: String,
    val weatherBannerRain: String,
    val pauseTitle: String,
    val resumeButton: String,
    val restartButton: String,
    val backToMenuButton: String,
    val gameOverTitle: String,
    val newRecordBadge: String,
    val roundScoreSubtitle: (Int) -> String,
    val statCoins: String,
    val statNearMiss: String,
    val statPoliceEvaded: String,
    val playAgainButton: String,
    val menuAndSkinsButton: String,
    val skinNames: List<String>,
    val weatherPrefLabel: (WeatherPreference) -> String,
    val feedbackText: (FeedbackKind) -> String
)

private val ZhStrings = GameStrings(
    subtitle = "极速赛车 · 警车拦截 · 磁铁护盾 · 动态天气",
    bestScoreBanner = { "🏆 历史最高分：$it" },
    bestShort = { "最高 $it" },
    startButton = "开始驾驶",
    hintTiltActive = "已开启重力感应：左右倾斜手机即可丝滑换道",
    hintTouchActive = "点击左/右半屏或滑动换道 · 吃磁铁吸金币 · 躲避变道警车",
    hintTiltBottom = "📱 左右倾斜手机换道（也支持点击/滑动）",
    hintTapLeft = "◀ 点左侧向左",
    hintTapRight = "点右侧向右 ▶",
    soundOn = "🔊 音效：开",
    soundOff = "🔇 音效：关",
    tiltUnsupported = "📱 重力：不支持",
    tiltOn = "📱 重力感应：开",
    tiltOnShort = "📱 重力：开",
    touchMode = "👆 触控模式",
    languageToggle = "🌐 中文 / EN",
    shieldHud = "🛡 护盾",
    nitroHud = "⚡ 氮气",
    magnetHud = "🧲 磁铁",
    policeAlert = "🚨 警车拦截！注意变道避让",
    weatherBannerDay = "☀ 天气放晴",
    weatherBannerNight = "🌙 进入黑夜模式",
    weatherBannerRain = "🌧 暴雨来袭",
    pauseTitle = "游戏暂停",
    resumeButton = "继续驾驶",
    restartButton = "重新开始",
    backToMenuButton = "返回主菜单",
    gameOverTitle = "发生碰撞!",
    newRecordBadge = "🎉 刷新最高纪录!",
    roundScoreSubtitle = { "本局得分 · 最高 $it" },
    statCoins = "收集金币",
    statNearMiss = "极限超车",
    statPoliceEvaded = "甩开警车",
    playAgainButton = "再来一局",
    menuAndSkinsButton = "更换赛车 / 主菜单",
    skinNames = listOf("烈焰红", "极光蓝", "闪电黄", "疾风绿"),
    weatherPrefLabel = { pref ->
        when (pref) {
            WeatherPreference.AUTO -> "动态天气"
            WeatherPreference.DAY -> "晴天"
            WeatherPreference.NIGHT -> "黑夜"
            WeatherPreference.RAIN -> "暴雨"
        }
    },
    feedbackText = { kind ->
        when (kind) {
            FeedbackKind.COIN -> "+20"
            FeedbackKind.SHIELD_ON -> "护盾激活!"
            FeedbackKind.NITRO_ON -> "氮气加速!"
            FeedbackKind.MAGNET_ON -> "金币磁铁!"
            FeedbackKind.SHIELD_SAVED -> "护盾抵挡!"
            FeedbackKind.NITRO_SMASH -> "+100 氮气撞飞!"
            FeedbackKind.NEAR_MISS -> "+50 极限超车!"
            FeedbackKind.POLICE_EVADED -> "+120 甩开警车!"
        }
    }
)

private val EnStrings = GameStrings(
    subtitle = "Police Chase · Magnet & Shield · Dynamic Weather",
    bestScoreBanner = { "🏆 Best Score: $it" },
    bestShort = { "BEST $it" },
    startButton = "START RACE",
    hintTiltActive = "Tilt Control ON: Tilt left or right to switch lanes",
    hintTouchActive = "Tap left/right or swipe to steer · Dodge weaving police",
    hintTiltBottom = "📱 Tilt phone to steer (Tap/Swipe also works)",
    hintTapLeft = "◀ Tap Left",
    hintTapRight = "Tap Right ▶",
    soundOn = "🔊 Sound: ON",
    soundOff = "🔇 Sound: OFF",
    tiltUnsupported = "📱 Tilt: N/A",
    tiltOn = "📱 Tilt: ON",
    tiltOnShort = "📱 Tilt: ON",
    touchMode = "👆 Touch",
    languageToggle = "🌐 EN / 中文",
    shieldHud = "🛡 Shield",
    nitroHud = "⚡ Nitro",
    magnetHud = "🧲 Magnet",
    policeAlert = "🚨 POLICE INTERCEPT! Watch lane shifts",
    weatherBannerDay = "☀ CLEAR SKIES",
    weatherBannerNight = "🌙 NIGHT MODE",
    weatherBannerRain = "🌧 HEAVY RAIN",
    pauseTitle = "PAUSED",
    resumeButton = "RESUME",
    restartButton = "RESTART",
    backToMenuButton = "MAIN MENU",
    gameOverTitle = "CRASHED!",
    newRecordBadge = "🎉 NEW HIGH SCORE!",
    roundScoreSubtitle = { "Score · Best $it" },
    statCoins = "Coins",
    statNearMiss = "Near Miss",
    statPoliceEvaded = "Escaped",
    playAgainButton = "PLAY AGAIN",
    menuAndSkinsButton = "Cars & Main Menu",
    skinNames = listOf("Blaze Red", "Cyber Blue", "Volt Yellow", "Turbo Green"),
    weatherPrefLabel = { pref ->
        when (pref) {
            WeatherPreference.AUTO -> "Dynamic"
            WeatherPreference.DAY -> "Day"
            WeatherPreference.NIGHT -> "Night"
            WeatherPreference.RAIN -> "Rain"
        }
    },
    feedbackText = { kind ->
        when (kind) {
            FeedbackKind.COIN -> "+20"
            FeedbackKind.SHIELD_ON -> "SHIELD ON!"
            FeedbackKind.NITRO_ON -> "NITRO BOOST!"
            FeedbackKind.MAGNET_ON -> "COIN MAGNET!"
            FeedbackKind.SHIELD_SAVED -> "SHIELD SAVED!"
            FeedbackKind.NITRO_SMASH -> "+100 SMASH!"
            FeedbackKind.NEAR_MISS -> "+50 NEAR MISS!"
            FeedbackKind.POLICE_EVADED -> "+120 ESCAPED!"
        }
    }
)

fun stringsFor(language: GameLanguage): GameStrings = when (language) {
    GameLanguage.ZH -> ZhStrings
    GameLanguage.EN -> EnStrings
}
