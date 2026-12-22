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
 * 空间音频控制器：
 * - 环境音轨：winter_loop.wav（AmbientAudioComponent 循环播放原创冬日八音盒圆舞曲）
 * - 空间交互音效：shake_chime.wav / bloom_chord.wav（ObjectAudioComponent 绑定在雪球实体上）
 */
internal class SpatialAudioController {
    private var ambientEntity: Entity? = null
    private var sfxEntity: Entity? = null
    private var loopResource: AudioResource? = null
    private var chimeResource: AudioResource? = null
    private var bloomResource: AudioResource? = null
    private var loopController: AudioPlayerController? = null
    private var activeSfxController: AudioPlayerController? = null
    private var initialized = false

    fun attachAndStart(ambientHost: Entity, globeHost: Entity) {
        if (initialized) return
        initialized = true
        ambientEntity = ambientHost
        sfxEntity = globeHost

        runCatching {
            ambientHost.components.set(
                AmbientAudioComponent::class.java,
                AmbientAudioComponent(0.52f, AmbientOrientationMode.ORIENTATION_ONLY),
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
        }.onFailure { err ->
            Log.w(AUDIO_TAG, "Spatial SFX unavailable on this runtime: ${err.message}")
        }
    }

    fun playShakeChime() {
        val host = sfxEntity ?: return
        val res = chimeResource ?: return
        runCatching {
            activeSfxController?.stop()
            activeSfxController = host.playAudio(res)
        }.onFailure { err ->
            Log.w(AUDIO_TAG, "playShakeChime skipped: ${err.message}")
        }
    }

    fun playBloomChord() {
        val host = sfxEntity ?: return
        val res = bloomResource ?: return
        runCatching {
            activeSfxController?.stop()
            activeSfxController = host.playAudio(res)
        }.onFailure { err ->
            Log.w(AUDIO_TAG, "playBloomChord skipped: ${err.message}")
        }
    }

    fun release() {
        runCatching { loopController?.stop() }
        runCatching { loopController?.close() }
        runCatching { activeSfxController?.stop() }
        runCatching { activeSfxController?.close() }
        runCatching { ambientEntity?.stopAllAudio() }
        runCatching { sfxEntity?.stopAllAudio() }
        runCatching { loopResource?.close() }
        runCatching { chimeResource?.close() }
        runCatching { bloomResource?.close() }
        loopController = null
        activeSfxController = null
        loopResource = null
        chimeResource = null
        bloomResource = null
        ambientEntity = null
        sfxEntity = null
        initialized = false
    }
}
