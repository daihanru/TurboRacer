# Turbo Racer (极速赛车) — 实现原理与代码导读

一款基于 **Jetpack Compose** 纯手写的 Android 2D 四车道无尽公路躲避游戏，**零第三方游戏引擎、零外部图片/音频素材**，全部画面由 `Canvas` 矢量绘制，全部音效由 Kotlin 代码实时波形合成。

---

## 1. 功能特性一览

- **核心玩法**：四车道公路闪避、车速随时间递增、极限超车（Near Miss +50）、警车拦截变道预警（甩开 +120）。
- **四大道具/机制**：金币（成串生成）、护盾（抵挡一次撞击 + 1.2 秒无敌保护）、氮气加速（3.6 秒无敌冲刺并撞飞障碍车 +100）、金币磁铁（6.5 秒跨车道吸附金币）。
- **天气与昼夜系统**：支持 **动态天气自动循环 / 晴天 / 黑夜 / 暴雨**，包含霓虹夜景灯光、远光灯锥、湿滑反光、斜飞雨滴与柔和闪电。
- **双操控方式**：默认支持点击左/右半屏与左右滑动换道；可在菜单或暂停页一键切换 **重力感应（倾斜手机）**。
- **程序化音效 + 震动**：动态跟随车速变频的循环引擎声 + 7 种低延迟游戏音效 + 触觉反馈。
- **本地持久化**：通过 `SharedPreferences` 自动记住历史最高分、音效开关、重力感应开关和天气偏好。

---

## 2. 项目结构（6 个核心文件）

所有游戏代码集中在 `app/src/main/java/com/example/myapplication/` 下，职责划分非常清晰：

| 文件 | 角色定位 | 核心职责 |
| :--- | :--- | :--- |
| `MainActivity.kt` | 应用入口 | 开启沉浸式全面屏（透明深色状态栏/导航栏），挂载 `DrivingGameScreen`。 |
| `game/GameModels.kt` | 数据模型 | 定义游戏状态、天气枚举、车辆类型（含尺寸/颜色/速度系数）、道具类型、粒子、雨滴、浮字提示与玩家赛车涂装。 |
| `game/DrivingGameEngine.kt` | 游戏引擎（大脑） | 管理游戏全部状态与物理规则：每帧更新位移、防死局刷车、警车追击 AI、磁铁吸金币、碰撞与计分判定、重力感应车道映射。 |
| `game/RoadCanvasRenderer.kt` | 渲染器（画笔） | 纯 Compose `Canvas` 绘制：根据当前天气调色盘分层画出草坪、路肩、车道、树木路灯、车辆、灯光、警灯、护盾、磁场、粒子与暴雨特效。 |
| `game/DrivingGameScreen.kt` | 界面与交互（外壳） | 驱动 60/120fps 游戏主循环、监听触摸手势与加速度传感器、绑定 `Lifecycle` 切后台自动暂停、绘制 HUD 与开始/暂停/结算弹窗。 |
| `game/GameSoundManager.kt` | 音效引擎（声音） | 通过数学波形公式生成 PCM WAV 音频文件供 `SoundPool` 播放短音效，并用循环 `AudioTrack` 动态模拟引擎轰鸣声。 |

> **阅读代码建议顺序**：`GameModels.kt` → `DrivingGameEngine.kt` → `RoadCanvasRenderer.kt` → `DrivingGameScreen.kt` → `GameSoundManager.kt`。

---

## 3. 整体架构与单帧运行流程

整个游戏采用经典的 **“输入 → 引擎逻辑更新 → 画面与声音渲染”** 单向循环架构：

```mermaid
flowchart LR
    Input["玩家输入<br/>点击 / 滑动 / 重力感应"] --> Engine["DrivingGameEngine<br/>更新位置、刷车、碰撞、计分"]
    Loop["withFrameNanos<br/>每帧计算 deltaTime"] --> Engine
    Engine -->|"frameTick++"| Canvas["RoadCanvasRenderer<br/>Canvas 每帧重绘画面"]
    Engine -->|"Compose State<br/>分数/速度/道具变化"| HUD["DrivingGameScreen<br/>HUD 与弹窗覆盖层"]
    Engine -->|"onGameEvent 回调"| Feedback["GameSoundManager + Haptic<br/>播放音效与触觉震动"]
```

### 为什么画面能稳定流畅（性能优化思路）？
在 Compose 中，如果每帧都去刷新整个界面树会非常耗电。本项目把状态拆成两层：
1. **高频变化的游戏世界数据**（车辆位置、路肩偏移、雨滴、粒子等）：保存在 `DrivingGameEngine` 的普通可变属性与集合中，每帧更新完只递增一次 `frameTick`。只有 `Canvas` 读取了 `frameTick`，因此**每帧只会重绘 `Canvas` 一块区域**。
2. **低频变化的 HUD 状态**（`score`、`coins`、`speedKmh`、`status`、`hasShield` 等）：使用 `mutableStateOf`，**只有数值真正改变时才会触发对应文字组件重组**。

---

## 4. 核心实现逻辑详解

### 4.1 帧率无关主循环（`DrivingGameScreen.kt`）
在 `LaunchedEffect(engine.status)` 中利用 Compose 的 `withFrameNanos` 获取每次屏幕刷新的纳秒时间戳，算出相邻两帧的时间差 `dt`（秒）：
- 所有物体的移动公式都是 `位置 += 速度 * dt`，因此无论在 60Hz 还是 120Hz 屏幕上，车速完全一致。
- `DrivingGameEngine.update()` 里将 `dt` 钳制在 `0f..0.05f` 之间，防止手机偶发卡顿或切回前台瞬间 `dt` 过大导致车辆“瞬移穿墙”。

### 4.2 归一化坐标系（适配所有屏幕）
引擎内部**完全不依赖像素（px）或 dp**，而是采用逻辑归一化坐标：
- **横向（X）**：用车道编号表示，范围 `0f ~ 3f`（4 条车道）。主角换道时，`playerLanePos` 平滑插值逼近 `targetLane`，差值越大车身倾角 `playerTiltDeg` 越大，营造转向压弯的动感。
- **纵向（Y）**：用屏幕高度比例表示，`0f` 为屏幕顶部，`1f` 为底部；主角车固定在 `playerY = 0.78f`，障碍车从 `-0.18f` 顶部外生成，超过 `1.22f` 后销毁。
- 真正绘制时，`RoadCanvasRenderer.kt` 里的 `computeRoadGeometry()` 根据当前画布宽高把逻辑坐标映射为屏幕像素，因此竖屏手机、折叠屏甚至平板都能保持合理比例。

### 4.3 防死局刷车 & 警车拦截 AI（`DrivingGameEngine.kt`）
1. **绝不刷出“四车并排墙”**：
   - `spawnTrafficWave()` 每次刷车前，先选定一条**保底通行车道 `guaranteedOpenLane`**（且与上一波保底车道的距离 `<= 2`，防止玩家跨度过大来不及变道）。
   - 其余车道还会检查顶部安全间距（`isLaneClearNearTop`），且行驶中实时检测同车道前车距离，防止快车追尾叠加在慢车上。
2. **警车拦截机制（`updatePoliceBehavior`）**：
   - 每隔约 14~20 秒刷出一辆红蓝爆闪的警车并触发警笛音效和顶部红蓝警告横幅。
   - 当警车驶入屏幕上方 `y ∈ [0.14, 0.38]` 区间时，如果不在玩家所在车道，会尝试向玩家方向切 1 条车道；但切道前会先检查目标车道是否空闲且**不会把所有车道堵死**。
   - 确认安全后，警车先进入 **0.55 秒预警状态（`pendingSwitchLane`）**，车身旁闪烁黄色三角箭头提示玩家，倒计时结束后才平滑并线。安全超过警车会触发 `+120 甩开警车!` 奖励。

### 4.4 宽容碰撞判定 & 道具逻辑（`DrivingGameEngine.kt`）
- **宽容判定（Forgiving Hitbox）**：采用 AABB 矩形碰撞，但刻意将判定宽高缩小到视觉尺寸的约 **75%~82%**（系数 `0.37f` 和 `0.41f`），避免出现“看着没蹭到却判死”的挫败感。
- **碰撞处理优先级**：
  1. **氮气冲刺中（`nitroSecondsLeft > 0`）**：直接把障碍车撞飞，爆出青色火花并加 `+100 氮气撞飞!`。
  2. **护盾破后的无敌保护期（`invulnerableRemaining > 0`）**：车身闪烁，安全穿过障碍物。
  3. **持有护盾（`hasShield == true`）**：消耗护盾，移除碰撞车辆，触发震屏并给予 **1.2 秒**无敌时间。
  4. **无保护**：触发 `triggerGameOver()`，屏幕抖动、爆出红黄火花，并刷新/保存最高分。
- **金币磁铁（`magnetSecondsLeft > 0`）**：在 `updatePickups()` 中，所有距离主角纵向 `0.44` 屏以内的金币都会以高速向主角当前的 `(playerLanePos, playerY)` 插值飞行，视觉上呈现全车道吸金效果。
- **极限超车（Near Miss）**：当障碍车刚从相邻车道擦过主角车尾（`laneDistance ∈ [0.65, 1.25]`），且玩家刚完成变道或处于高速行驶时，自动奖励 `+50 极限超车!`。

### 4.5 双操控体系：触控 + 重力感应（`DrivingGameScreen.kt`）
1. **点击 + 滑动无缝共存**：
   - 使用底层 `awaitEachGesture` 统一监听手指按下、拖动与抬起：
   - 拖动距离超过 `36.dp` 立即按方向换道并重置滑动锚点（长滑可连续换多条道）；
   - 如果手指抬起时未触发滑动，则按点击位置在屏幕左半边还是右半边决定向左或向右换道。
2. **防抖重力感应（加速度传感器）**：
   - 仅在“开启重力感应 **且** 处于游戏中”时注册 `Sensor.TYPE_ACCELEROMETER`，暂停或退出立刻注销以省电。
   - 原始传感器数据先经过 **低通滤波**（`filteredX += 0.22f * (rawX - filteredX)`）滤除手抖噪声。
   - `updateTiltInput()` 将倾斜值按 `[-2.15, 0, +2.15]` 划分为 4 个车道，并加入 `0.38f` 的**滞回缓冲带（Hysteresis）**——就像空调温控器一样，防止手机刚好停在临界角度时赛车在两条车道间疯狂来回抽搐。

### 4.6 零素材程序化音效引擎（`GameSoundManager.kt`）
本游戏没有任何 `.mp3`/`.wav` 资源文件，音频完全通过数学公式合成 16-bit 22050Hz 单声道 PCM 数据：
- **7 种短音效（`SoundPool`）**：首次启动时在应用缓存目录 `cacheDir/turbo_lane_sfx_v1/` 生成并写入标准 WAV 文件头和 PCM 波形（后续直接复用）：
  - **金币**：E6 (1318Hz) → B6 (1975Hz) 双音阶清脆铃声。
  - **超车呼啸**：低通滤波白噪声（模拟风声）+ 420Hz→140Hz 下滑音调（模拟多普勒效应）。
  - **警笛**：660Hz ↔ 1020Hz 正弦频率调制双音警报。
  - **碰撞**：低频重击下潜（140Hz→32Hz）叠加滤波爆裂噪声。
  - **道具 / 护盾破裂 / 换道**：上升琶音、高频碎裂声与轻快气动滴答声。
- **连续动态引擎声（`AudioTrack.MODE_STATIC`）**：
  - 合成一段恰好 **0.5 秒、包含整数倍周期（基频 64Hz + 2/3/4 次谐波）** 的波形缓冲，设置 `setLoopPoints(0, size, -1)` 无限无缝循环，首尾衔接零爆音。
  - 运行时只需根据 `speedKmh` 和是否开启氮气实时调整 `track.playbackRate`（采样播放速率），即可实现踩油门加速时引擎声调自然拉高的逼真效果。

### 4.7 分层渲染与动态天气（`RoadCanvasRenderer.kt`）
每一帧按由远及近的顺序在 `Canvas` 上依次绘制：
1. **震屏偏移**：碰撞或破盾时通过 `translate(shakeX, shakeY)` 让整个画面短暂抖动。
2. **背景与公路**：按当前天气（`DAY` / `NIGHT` / `RAIN`）切换 `WeatherPalette` 调色盘，绘制滚动条纹草坪、红白/霓虹路肩、沥青路面、雨天湿滑反光带和滚动虚线。
3. **路边景物**：滚动的树冠、灌木和带放射光晕的路灯（黑夜模式下路灯光晕面积放大）。
4. **道具与交通车**：带呼吸缩放的金币/护盾/氮气/磁铁图标，以及轿车、出租车、跑车、卡车和红蓝爆闪警车。
5. **特效与主角赛车**：尾焰/碰撞粒子 → 磁铁紫色脉冲光环 → 主角远光灯锥（黑夜与暴雨自动变长变亮） → 氮气双排尾焰 → 带车身倾角与尾翼的主角赛车 → 护盾能量罩。
6. **顶层氛围**：夜景/雨天环境暗角滤镜 → 暴雨斜飞雨丝与随机柔和闪电 → 氮气两侧高速速度线。

---

## 5. 游戏状态机流转

```mermaid
stateDiagram-v2
    [*] --> READY : 启动应用（背景公路缓速滚动，可实时预览涂装与天气）
    READY --> PLAYING : 点击“开始驾驶”
    PLAYING --> PAUSED : 点击暂停 / 切到后台 (ON_PAUSE)
    PAUSED --> PLAYING : 点击“继续驾驶”
    PAUSED --> READY : 返回主菜单
    PLAYING --> GAME_OVER : 无护盾无氮气状态下发生碰撞
    GAME_OVER --> PLAYING : 点击“再来一局”
    GAME_OVER --> READY : 点击“更换赛车 / 主菜单”
```

---

## 6. 想自己魔改手感？常用参数速查表

如果你想自己动手调整游戏难度或手感，可以直接修改以下位置：

| 想调整的内容 | 文件位置 | 关键变量 / 代码位置 |
| :--- | :--- | :--- |
| 初始速度与加速曲线 | `DrivingGameEngine.kt` | `baseRoadSpeed = (0.72f + elapsedSeconds * 0.014f).coerceAtMost(1.55f)` |
| 换道响应快慢 | `DrivingGameEngine.kt` | `steerSpeed = 14f`（数值越大换道越快） |
| 碰撞判定松紧 | `DrivingGameEngine.kt` | `combinedHalfWidthLanes` (`0.37f`) 与 `combinedHalfHeight` (`0.41f`) |
| 氮气 / 磁铁持续时间 | `DrivingGameEngine.kt` | `nitroSecondsLeft = 3.6f`、`magnetSecondsLeft = 6.5f` |
| 警车出现频率 | `DrivingGameEngine.kt` | `policeSpawnTimer`（初始 `11.0f`，之后 `14~20` 秒） |
| 天气自动切换间隔 | `DrivingGameEngine.kt` | `weatherCycleTimer = 24f`（默认每 24 秒切一次天气） |
| 重力感应灵敏度 | `DrivingGameEngine.kt` | `updateTiltInput()` 中的 `leftOuter = 2.15f`、`hysteresis = 0.38f` |
| 引擎与音效音量 | `GameSoundManager.kt` | `play()` 中的 `volume` 以及 `updateEngine()` 中的 `track.setVolume(...)` |
| 赛车涂装配色 | `GameModels.kt` | `PlayerCarSkins` 列表 |

---

## 7. 构建与运行

- **环境要求**：Android Studio（支持 Kotlin + Jetpack Compose），`minSdk = 24`，`compileSdk = 37`。
- **命令行编译 Debug APK**：
  ```bash
  ./gradlew :app:assembleDebug
  ```
- **直接运行**：在 Android Studio 中选择模拟器或 Android 真机，点击 **Run** 即可试玩（体验重力感应建议使用真机，或使用模拟器的 Virtual Sensors 面板）。
