package com.hankguo.outsidetheglobe.input

import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Standard Casiez et al. (CHI 2012) One-Euro adaptive low-pass filter for scalar signals.
 * Allocation-free in the hot path: calm when still, snappy when moving fast.
 */
class OneEuroFilterFloat(
    val minCutoff: Float = 1.2f,
    val beta: Float = 0.04f,
    val dCutoff: Float = 1.0f,
) {
    private var initialized = false
    private var prevX = 0f
    private var prevDx = 0f

    fun filter(value: Float, dtSec: Float): Float {
        if (!value.isFinite()) return prevX
        val dt = if (dtSec.isFinite() && dtSec > 1e-4f) dtSec.coerceAtMost(0.25f) else DEFAULT_DT_SEC
        if (!initialized) {
            initialized = true
            prevX = value
            prevDx = 0f
            return value
        }
        val dx = (value - prevX) / dt
        val aD = smoothingFactor(dt, dCutoff)
        val edx = prevDx + aD * (dx - prevDx)
        val cutoff = (minCutoff + beta * abs(edx)).coerceAtLeast(0.05f)
        val a = smoothingFactor(dt, cutoff)
        val filtered = prevX + a * (value - prevX)
        prevX = filtered
        prevDx = edx
        return filtered
    }

    fun reset() {
        initialized = false
        prevX = 0f
        prevDx = 0f
    }

    private fun smoothingFactor(dt: Float, cutoffHz: Float): Float {
        val r = (2.0 * PI * cutoffHz.toDouble() * dt.toDouble()).toFloat()
        return r / (r + 1f)
    }

    companion object {
        private const val DEFAULT_DT_SEC = 1f / 90f
    }
}

/**
 * 3D One-Euro filter composed of three independent scalar filters.
 */
class OneEuroFilterVector3(
    minCutoff: Float = 1.2f,
    beta: Float = 0.04f,
    dCutoff: Float = 1.0f,
) {
    private val fx = OneEuroFilterFloat(minCutoff, beta, dCutoff)
    private val fy = OneEuroFilterFloat(minCutoff, beta, dCutoff)
    private val fz = OneEuroFilterFloat(minCutoff, beta, dCutoff)

    fun filter(value: Vector3, dtSec: Float): Vector3 = Vector3(
        fx.filter(value.x, dtSec),
        fy.filter(value.y, dtSec),
        fz.filter(value.z, dtSec),
    )

    fun reset() {
        fx.reset()
        fy.reset()
        fz.reset()
    }
}

/**
 * Ring-buffer detector for physical snow-globe shaking.
 * Triggers when peak speed exceeds [velocityThresholdMps] and velocity reverses at least
 * [minReversals] times within [windowSec], respecting [cooldownSec].
 */
class ShakeDetector(
    val velocityThresholdMps: Float = 0.55f,
    val minReversals: Int = 2,
    val windowSec: Float = 0.38f,
    val cooldownSec: Float = 0.45f,
    capacity: Int = 64,
) {
    private val cap = capacity.coerceAtLeast(8)
    private val xs = FloatArray(cap)
    private val ys = FloatArray(cap)
    private val zs = FloatArray(cap)
    private val ts = DoubleArray(cap)
    private var head = 0
    private var count = 0
    private var lastTriggerSec = Double.NEGATIVE_INFINITY

    /**
     * Adds a 3D position sample at [timeSec]. Returns shake intensity (> 0) when triggered, else 0f.
     */
    fun update(position: Vector3, timeSec: Double): Float {
        if (!position.isFinite() || !timeSec.isFinite()) return 0f
        if (count > 0) {
            val prevIdx = (head - 1 + cap) % cap
            val dt = timeSec - ts[prevIdx]
            if (dt < 0.0) {
                reset()
            } else if (dt < 1e-4) {
                return 0f
            }
        }

        xs[head] = position.x
        ys[head] = position.y
        zs[head] = position.z
        ts[head] = timeSec
        head = (head + 1) % cap
        if (count < cap) count++

        if (timeSec - lastTriggerSec < cooldownSec || count < 4) return 0f

        var reversals = 0
        var peakSpeed = 0f
        var prevDirX = 0f
        var prevDirY = 0f
        var prevDirZ = 0f
        var hasPrevDir = false

        val oldestAllowed = timeSec - windowSec.toDouble()
        val startOffset = count - 1
        var prevSampleIdx = -1

        for (i in startOffset downTo 0) {
            val idx = (head - 1 - i + cap) % cap
            if (ts[idx] < oldestAllowed) continue
            if (prevSampleIdx < 0) {
                prevSampleIdx = idx
                continue
            }
            val dt = (ts[idx] - ts[prevSampleIdx]).toFloat()
            if (dt < 0.004f) continue

            val vx = (xs[idx] - xs[prevSampleIdx]) / dt
            val vy = (ys[idx] - ys[prevSampleIdx]) / dt
            val vz = (zs[idx] - zs[prevSampleIdx]) / dt
            val speed = sqrt(vx * vx + vy * vy + vz * vz)
            prevSampleIdx = idx

            if (speed < velocityThresholdMps) continue
            if (speed > peakSpeed) peakSpeed = speed

            val dx = vx / speed
            val dy = vy / speed
            val dz = vz / speed
            if (hasPrevDir) {
                val dot = dx * prevDirX + dy * prevDirY + dz * prevDirZ
                if (dot < -0.25f) {
                    reversals++
                    prevDirX = dx
                    prevDirY = dy
                    prevDirZ = dz
                }
            } else {
                hasPrevDir = true
                prevDirX = dx
                prevDirY = dy
                prevDirZ = dz
            }
        }

        if (reversals >= minReversals && peakSpeed >= velocityThresholdMps) {
            lastTriggerSec = timeSec
            count = 0
            head = 0
            return (peakSpeed / (velocityThresholdMps * 1.6f)).coerceIn(0.45f, 1.8f)
        }
        return 0f
    }

    fun reset() {
        head = 0
        count = 0
        lastTriggerSec = Double.NEGATIVE_INFINITY
    }
}
