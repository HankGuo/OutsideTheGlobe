package com.hankguo.outsidetheglobe.content

import android.util.Log
import com.pico.spatial.core.ecs.AmbientAudioComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AmbientOrientationMode
import com.pico.spatial.core.ecs.audio.AmbisonicsType
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.AudioResourceConfig
import com.pico.spatial.core.ecs.resource.AudioResource

private const val AUDIO_TAG = "OutsideTheGlobeAudio"

/**
 * V7 空间音频控制器：
 * - 环境音轨：winter_loop.wav（原创冬日八音盒圆舞曲）
 * - 空间交互音效：shake_chime / bloom_chord / secret_chime / mood_shift（绑定在雪球实体上）
 */
internal class SpatialAudioController {
    private var ambientEntity: Entity? = null
    private var sfxEntity: Entity? = null
    private var loopResource: AudioResource? = null
    private var chimeResource: AudioResource? = null
    private var bloomResource: AudioResource? = null
    private var secretResource: AudioResource? = null
    private var moodResource: AudioResource? = null
    private var loopController: AudioPlayerController? = null
    private val sfxPool = arrayOfNulls<AudioPlayerController>(4)
    private var nextSfxSlot = 0
    private var initialized = false

    fun attachAndStart(ambientHost: Entity, globeHost: Entity) {
        if (initialized) return
        initialized = true
        ambientEntity = ambientHost
        sfxEntity = globeHost

        runCatching {
            ambientHost.components.set(
                AmbientAudioComponent::class.java,
                AmbientAudioComponent(0.48f, AmbientOrientationMode.ORIENTATION_ONLY),
            )
            val loopCfg = AudioResourceConfig("default", AmbisonicsType.NONE, false, true)
            loopResource = AudioResource.load(
                "winter_loop",
                "asset://audio/winter_loop.wav",
                LoadType.FROM_ASSETS,
                loopCfg,
            )
            loopResource?.let { res ->
                loopController = ambientHost.playAudio(res).apply {
                    setLoop(true)
                }
            }
        }.onFailure { err ->
            Log.w(AUDIO_TAG, "Ambient audio unavailable on this runtime: ${err.message}")
        }

        runCatching {
            globeHost.components.set(
                ObjectAudioComponent::class.java,
                ObjectAudioComponent(),
            )
            chimeResource = AudioResource.load(
                "shake_chime",
                "asset://audio/shake_chime.wav",
                LoadType.FROM_ASSETS,
            )
            bloomResource = AudioResource.load(
                "bloom_chord",
                "asset://audio/bloom_chord.wav",
                LoadType.FROM_ASSETS,
            )
            secretResource = AudioResource.load(
                "secret_chime",
                "asset://audio/secret_chime.wav",
                LoadType.FROM_ASSETS,
            )
            moodResource = AudioResource.load(
                "mood_shift",
                "asset://audio/mood_shift.wav",
                LoadType.FROM_ASSETS,
            )
        }.onFailure { err ->
            Log.w(AUDIO_TAG, "Spatial SFX unavailable on this runtime: ${err.message}")
        }
    }

    private fun playOneShot(label: String, res: AudioResource?) {
        val host = sfxEntity ?: return
        val audio = res ?: return
        runCatching {
            val slot = nextSfxSlot
            nextSfxSlot = (nextSfxSlot + 1) % sfxPool.size
            sfxPool[slot]?.let { prev ->
                runCatching { prev.stop() }
                runCatching { prev.close() }
            }
            sfxPool[slot] = host.playAudio(audio)
        }.onFailure { err ->
            Log.w(AUDIO_TAG, "$label skipped: ${err.message}")
        }
    }

    fun playShakeChime() = playOneShot("playShakeChime", chimeResource)

    fun playBloomChord() = playOneShot("playBloomChord", bloomResource)

    fun playSecretChime() = playOneShot("playSecretChime", secretResource ?: chimeResource)

    fun playMoodShift() = playOneShot("playMoodShift", moodResource ?: chimeResource)

    fun release() {
        runCatching { loopController?.stop() }
        runCatching { loopController?.close() }
        for (i in sfxPool.indices) {
            runCatching { sfxPool[i]?.stop() }
            runCatching { sfxPool[i]?.close() }
            sfxPool[i] = null
        }
        nextSfxSlot = 0
        runCatching { ambientEntity?.stopAllAudio() }
        runCatching { sfxEntity?.stopAllAudio() }
        runCatching { loopResource?.close() }
        runCatching { chimeResource?.close() }
        runCatching { bloomResource?.close() }
        runCatching { secretResource?.close() }
        runCatching { moodResource?.close() }
        loopController = null
        loopResource = null
        chimeResource = null
        bloomResource = null
        secretResource = null
        moodResource = null
        ambientEntity = null
        sfxEntity = null
        initialized = false
    }
}
