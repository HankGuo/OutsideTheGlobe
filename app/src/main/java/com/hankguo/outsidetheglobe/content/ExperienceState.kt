package com.hankguo.outsidetheglobe.content

import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

internal enum class Act(val stepTag: String, val durationSec: Float) {
    PLACING("01 · 落球", 2.2f),     // 2.2s 落球到桌面
    IDLE("02 · 待摇醒", 3.6f),       // 3.6s 静候展示（自动演示模式推进）
    SHAKE("02 · 摇醒", 2.8f),       // 2.8s 摇晃雪球、暖灯渐亮、雪涡旋起
    OVERFLOW("03 · 溢出", 6.5f),   // 6.5s 圣诞树、雪村与黄铜提灯真实尺度铺满客厅
    REVEAL("04 · 反转", 5.5f),     // 5.5s 巨型玻璃球穹顶升起，反罩整个真实客厅
}

internal enum class LightingMood(
    val label: String,
    val pointColor: Color4,
    val spotColor: Color4,
    val dirColor: Color4,
    val pointBase: Float,
    val spotBase: Float,
    val dirBase: Float,
    val rimGlowEmissive: Color4,
) {
    WARM_GOLD(
        label = "暖金圣诞",
        pointColor = Color4(1.00f, 0.82f, 0.52f, 1f),
        spotColor = Color4(0.80f, 0.93f, 1.00f, 1f),
        dirColor = Color4(1.00f, 0.97f, 0.92f, 1f),
        pointBase = 6200f,
        spotBase = 4800f,
        dirBase = 24000f,
        rimGlowEmissive = Color4(0.22f, 0.17f, 0.08f, 1f),
    ),
    AURORA_FROST(
        label = "极光冰晶",
        pointColor = Color4(0.58f, 0.94f, 1.00f, 1f),
        spotColor = Color4(0.46f, 0.98f, 0.86f, 1f),
        dirColor = Color4(0.88f, 0.95f, 1.00f, 1f),
        pointBase = 6200f,
        spotBase = 5200f,
        dirBase = 21000f,
        rimGlowEmissive = Color4(0.10f, 0.22f, 0.28f, 1f),
    ),
    COZY_HEARTH(
        label = "炉火童话",
        pointColor = Color4(1.00f, 0.68f, 0.36f, 1f),
        spotColor = Color4(1.00f, 0.88f, 0.64f, 1f),
        dirColor = Color4(0.98f, 0.92f, 0.86f, 1f),
        pointBase = 6800f,
        spotBase = 4600f,
        dirBase = 20000f,
        rimGlowEmissive = Color4(0.24f, 0.14f, 0.06f, 1f),
    ),
}

internal val NAMEPLATE_PRESETS = listOf(
    "致 2026 的冬天 · Outside the Globe",
    "圣诞快乐 · Merry Christmas 2026",
    "致正在看这段视频的你 · 冬日限定",
    "致 HANK · 2026 冬日客厅纪念",
)

internal data class ActCopy(
    val badge: String,
    val title: String,
    val subtitle: String,
    val primaryAction: String,
)

internal fun copyFor(act: Act, nameplate: String): ActCopy = when (act) {
    Act.PLACING -> ActCopy(
        badge = act.stepTag,
        title = "正在寻找你的桌面",
        subtitle = "一颗装不下客厅的雪球正在落下",
        primaryAction = "立即摇醒",
    )
    Act.IDLE -> ActCopy(
        badge = act.stepTag,
        title = "一颗装不下客厅的雪球",
        subtitle = "点击雪球或按下按钮，摇醒里面的冬天",
        primaryAction = "摇醒雪球",
    )
    Act.SHAKE -> ActCopy(
        badge = act.stepTag,
        title = "雪花与炉火被摇醒了",
        subtitle = "微缩木屋亮起暖灯，雪涡在球内翻涌",
        primaryAction = "小镇溢出",
    )
    Act.OVERFLOW -> ActCopy(
        badge = act.stepTag,
        title = "冬日小镇长满了你的客厅",
        subtitle = "轻触树换光色，点提灯再摇雪",
        primaryAction = "反转空间",
    )
    Act.REVEAL -> ActCopy(
        badge = act.stepTag,
        title = "你的客厅，也是一枚雪球",
        subtitle = nameplate,
        primaryAction = "回到桌面",
    )
}

internal class StoryController {
    var act: Act = Act.PLACING
        private set
    private var elapsedSec = 0f
    var autoShowcase: Boolean = true
        private set
    private var moodIndex = 0
    private var nameplateIndex = 0

    var animTimeSec = 0f
        private set
    var shakeImpulseSec = 0f
        private set
    var lanternFlareSec = 0f
        private set
    var arrival = 0f
        private set
    var overflowMix = 0f
        private set
    var revealMix = 0f
        private set
    var snowIntensity = 0.25f
        private set

    // 让缩放和霜花各只经过一次缓动，反向或中途再触发时沿原曲线折返。
    private var overflowPhase = 0f
    private var revealPhase = 0f
    private var shakeDuration = 0f
    val shakeAngle: Float
        get() {
            if (shakeImpulseSec <= 0f) return 0f
            val age = shakeDuration - shakeImpulseSec
            val envelope = smoothStep(age / 0.14f) * smoothStep(shakeImpulseSec / shakeDuration)
            return kotlin.math.sin(age * 16f) * 9.5f * envelope
        }

    val mood: LightingMood get() = LightingMood.entries[moodIndex]
    val nameplate: String get() = NAMEPLATE_PRESETS[nameplateIndex]

    private fun pulse(duration: Float) {
        shakeDuration = duration
        shakeImpulseSec = duration
    }

    private fun transitionTo(next: Act, onEnter: ((Act) -> Unit)? = null) {
        act = next
        elapsedSec = 0f
        if (next == Act.SHAKE) pulse(2.4f)
        onEnter?.invoke(next)
    }

    private fun nextAct() = when (act) {
        Act.PLACING, Act.REVEAL -> Act.IDLE
        Act.IDLE -> Act.SHAKE
        Act.SHAKE -> Act.OVERFLOW
        Act.OVERFLOW -> Act.REVEAL
    }

    /** 主按钮或手势推进：落球时允许直接摇醒。 */
    fun advanceManually(onEnter: ((Act) -> Unit)? = null) {
        autoShowcase = false
        transitionTo(if (act == Act.PLACING) Act.SHAKE else nextAct(), onEnter)
    }

    /** 随时再摇一场雪：不打断当前幕，立即叠加摇晃脉冲、雪涡与铃铛 */
    fun triggerShakeBurst() {
        if (act == Act.PLACING || act == Act.IDLE) {
            transitionTo(Act.SHAKE)
        } else {
            pulse(2.2f)
        }
    }

    fun cycleMood() {
        moodIndex = (moodIndex + 1) % LightingMood.entries.size
        lanternFlareSec = 1.4f
    }

    fun cycleNameplate() {
        nameplateIndex = (nameplateIndex + 1) % NAMEPLATE_PRESETS.size
    }

    fun triggerLanternFlare() {
        lanternFlareSec = 1.8f
    }

    fun toggleAutoShowcase() {
        autoShowcase = !autoShowcase
        if (autoShowcase) elapsedSec = 0f
    }

    /** 同一帧时钟推进剧情、脉冲和几何变化。恢复前台时限制单步，避免直接跳幕。 */
    fun advanceSmooth(dtSec: Float, onAutoTransition: ((Act) -> Unit)? = null) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        animTimeSec += dt
        elapsedSec += dt
        shakeImpulseSec = (shakeImpulseSec - dt).coerceAtLeast(0f)
        lanternFlareSec = (lanternFlareSec - dt).coerceAtLeast(0f)

        val timed = autoShowcase || act == Act.PLACING || act == Act.SHAKE
        if (timed && elapsedSec + 0.0001f >= act.durationSec) {
            val remaining = (elapsedSec - act.durationSec).coerceAtLeast(0f)
            transitionTo(nextAct(), onAutoTransition)
            elapsedSec = remaining
        }

        arrival = smoothStep(animTimeSec / Act.PLACING.durationSec)
        val inRoom = act == Act.OVERFLOW || act == Act.REVEAL
        overflowPhase = (overflowPhase + if (inRoom) dt / 2.6f else -dt / 1.75f).coerceIn(0f, 1f)
        revealPhase = (revealPhase + if (act == Act.REVEAL) dt / 2.2f else -dt / 1.2f).coerceIn(0f, 1f)
        overflowMix = smoothStep(overflowPhase)
        revealMix = smoothStep(revealPhase)

        val targetSnow = when (act) {
            Act.PLACING -> 0.22f
            Act.IDLE -> 0.30f
            Act.SHAKE -> 0.92f
            Act.OVERFLOW -> 0.85f
            Act.REVEAL -> 1.00f
        } + if (shakeImpulseSec > 0f) 0.35f else 0f

        val snowAlpha = 1f - kotlin.math.exp(-dt * 2.10f)
        snowIntensity = lerp(snowIntensity, targetSnow.coerceIn(0f, 1.35f), snowAlpha)
    }
}

internal fun smoothStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

internal fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun lerp(a: Vector3, b: Vector3, t: Float): Vector3 =
    Vector3(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t))
