package com.hankguo.outsidetheglobe.content

import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3

internal enum class Act(val stepTag: String, val durationTicks: Int) {
    PLACING("01 · 落球", 44),     // 2.2s 落球到桌面
    IDLE("02 · 待摇醒", 72),       // 3.6s 静候展示（自动演示模式推进）
    SHAKE("02 · 摇醒", 56),       // 2.8s 摇晃雪球、暖灯渐亮、雪涡旋起
    OVERFLOW("03 · 溢出", 130),   // 6.5s 圣诞树、雪村与黄铜提灯真实尺度铺满客厅
    REVEAL("04 · 反转", 110),     // 5.5s 巨型玻璃球穹顶升起，反罩整个真实客厅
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
        pointColor = Color4(1.00f, 0.84f, 0.56f, 1f),
        spotColor = Color4(0.78f, 0.92f, 1.00f, 1f),
        dirColor = Color4(1.00f, 0.98f, 0.94f, 1f),
        pointBase = 5400f,
        spotBase = 4400f,
        dirBase = 36000f,
        rimGlowEmissive = Color4(0.65f, 0.50f, 0.20f, 1f),
    ),
    AURORA_FROST(
        label = "极光冰晶",
        pointColor = Color4(0.58f, 0.94f, 1.00f, 1f),
        spotColor = Color4(0.46f, 0.98f, 0.86f, 1f),
        dirColor = Color4(0.88f, 0.95f, 1.00f, 1f),
        pointBase = 5400f,
        spotBase = 4800f,
        dirBase = 30000f,
        rimGlowEmissive = Color4(0.28f, 0.56f, 0.65f, 1f),
    ),
    COZY_HEARTH(
        label = "炉火童话",
        pointColor = Color4(1.00f, 0.70f, 0.40f, 1f),
        spotColor = Color4(1.00f, 0.88f, 0.64f, 1f),
        dirColor = Color4(0.98f, 0.93f, 0.88f, 1f),
        pointBase = 5800f,
        spotBase = 4200f,
        dirBase = 29000f,
        rimGlowEmissive = Color4(0.66f, 0.38f, 0.16f, 1f),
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
        subtitle = "圣诞树、木屋与黄铜提灯以真实尺度落地 · 可点击树与提灯互动",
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
    var actTicks: Int = 0
        private set
    var totalTicks: Int = 0
        private set
    var autoShowcase: Boolean = true
    var moodIndex: Int = 0
    var nameplateIndex: Int = 0
    var shakeImpulseTicks: Int = 0
    var lanternFlareTicks: Int = 0

    // 平滑插值状态（0..1）
    var overflowMix: Float = 0f
    var revealMix: Float = 0f
    var snowIntensity: Float = 0.25f

    val mood: LightingMood get() = LightingMood.entries[moodIndex]
    val nameplate: String get() = NAMEPLATE_PRESETS[nameplateIndex]

    fun progress(): Float = (actTicks.toFloat() / act.durationTicks.toFloat()).coerceIn(0f, 1f)

    fun transitionTo(next: Act, onEnter: ((Act) -> Unit)? = null) {
        if (act == next && next != Act.SHAKE) return
        act = next
        actTicks = 0
        if (next == Act.SHAKE) {
            shakeImpulseTicks = 48
        }
        onEnter?.invoke(next)
    }

    /** 主按钮或手势推进：永不锁死，每一幕都能立即响应 */
    fun advanceManually(onEnter: ((Act) -> Unit)? = null) {
        autoShowcase = false
        val next = when (act) {
            Act.PLACING, Act.IDLE -> Act.SHAKE
            Act.SHAKE -> Act.OVERFLOW
            Act.OVERFLOW -> Act.REVEAL
            Act.REVEAL -> Act.IDLE
        }
        transitionTo(next, onEnter)
    }

    /** 随时再摇一场雪：不打断当前幕，立即叠加摇晃脉冲、雪涡与铃铛 */
    fun triggerShakeBurst() {
        shakeImpulseTicks = 44
        if (act == Act.PLACING || act == Act.IDLE) {
            transitionTo(Act.SHAKE)
        }
    }

    fun cycleMood() {
        moodIndex = (moodIndex + 1) % LightingMood.entries.size
        lanternFlareTicks = 28
    }

    fun cycleNameplate() {
        nameplateIndex = (nameplateIndex + 1) % NAMEPLATE_PRESETS.size
    }

    fun triggerLanternFlare() {
        lanternFlareTicks = 36
    }

    fun toggleAutoShowcase() {
        autoShowcase = !autoShowcase
        actTicks = 0
    }

    fun step(onAutoTransition: ((Act) -> Unit)? = null) {
        totalTicks++
        actTicks++
        if (shakeImpulseTicks > 0) shakeImpulseTicks--
        if (lanternFlareTicks > 0) lanternFlareTicks--

        // 平滑目标混合系数，确保手动切换或自动演出永远无缝丝滑
        val targetOverflow = when (act) {
            Act.OVERFLOW -> 1f
            Act.REVEAL -> 0.82f // 反转时客厅圣诞树与木屋继续温暖存在，被巨型雪球罩住
            else -> 0f
        }
        val targetReveal = if (act == Act.REVEAL) 1f else 0f
        val targetSnow = when (act) {
            Act.PLACING -> 0.22f
            Act.IDLE -> 0.30f
            Act.SHAKE -> 0.92f
            Act.OVERFLOW -> 0.85f
            Act.REVEAL -> 1.00f
        } + if (shakeImpulseTicks > 0) 0.35f else 0f

        overflowMix = lerp(overflowMix, targetOverflow, 0.065f)
        revealMix = lerp(revealMix, targetReveal, 0.055f)
        snowIntensity = lerp(snowIntensity, targetSnow.coerceIn(0f, 1.35f), 0.10f)

        if (!autoShowcase) {
            // 仅在 PLACING 和 SHAKE 结束时自动落稳到下一幕，IDLE/OVERFLOW/REVEAL 完全留给用户自由探索
            if (act == Act.PLACING && actTicks >= act.durationTicks) {
                transitionTo(Act.IDLE, onAutoTransition)
            } else if (act == Act.SHAKE && actTicks >= act.durationTicks) {
                transitionTo(Act.OVERFLOW, onAutoTransition)
            }
            return
        }

        if (actTicks >= act.durationTicks) {
            val next = when (act) {
                Act.PLACING -> Act.IDLE
                Act.IDLE -> Act.SHAKE
                Act.SHAKE -> Act.OVERFLOW
                Act.OVERFLOW -> Act.REVEAL
                Act.REVEAL -> Act.IDLE
            }
            transitionTo(next, onAutoTransition)
        }
    }
}

internal fun easeInOutCubic(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    val u = -2f * c + 2f
    return if (c < 0.5f) 4f * c * c * c else 1f - u * u * u / 2f
}

internal fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun lerp(a: Vector3, b: Vector3, t: Float): Vector3 =
    Vector3(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t))
