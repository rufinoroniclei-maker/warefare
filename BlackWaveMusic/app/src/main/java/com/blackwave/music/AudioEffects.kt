package com.blackwave.music

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer

/**
 * Effects are attached to ExoPlayer's audio session.
 * Bass and spatial processing stay off at zero strength; a small,
 * adjustable loudness compensation helps offset perceived level loss.
 */
object AudioEffects {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var effectsEnabled = false
    private var bassStrength = 0
    private var virtualizerStrength = 0
    private var outputCompensationMb = 150

    @Synchronized
    fun attach(audioSessionId: Int) {
        release()
        if (audioSessionId <= 0) return
        runCatching { Equalizer(0, audioSessionId) }.onSuccess { equalizer = it }
        runCatching { BassBoost(0, audioSessionId) }.onSuccess { bassBoost = it }
        runCatching { Virtualizer(0, audioSessionId) }.onSuccess { virtualizer = it }
        runCatching {
            LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(outputCompensationMb)
                enabled = outputCompensationMb > 0
            }
        }.onSuccess { loudnessEnhancer = it }
        applyEnabledState()
    }

    @Synchronized
    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
    }

    @Synchronized
    fun isAvailable(): Boolean = equalizer != null

    @Synchronized
    fun bandCount(): Int = runCatching { equalizer?.numberOfBands?.toInt() ?: 0 }.getOrDefault(0)

    @Synchronized
    fun bandLevelRange(): Pair<Int, Int> = runCatching {
        val range = equalizer?.bandLevelRange
        if (range != null && range.size >= 2) range[0].toInt() to range[1].toInt() else -1500 to 1500
    }.getOrDefault(-1500 to 1500)

    @Synchronized
    fun bandCenterFrequency(index: Int): Int = runCatching {
        equalizer?.getCenterFreq(index.toShort()) ?: 0
    }.getOrDefault(0)

    @Synchronized
    fun bandLevel(index: Int): Int = runCatching {
        equalizer?.getBandLevel(index.toShort())?.toInt() ?: 0
    }.getOrDefault(0)

    @Synchronized
    fun setBandLevel(index: Int, level: Int) {
        runCatching { equalizer?.setBandLevel(index.toShort(), level.toShort()) }
    }

    @Synchronized
    fun presetNames(): List<String> = runCatching {
        val eq = equalizer ?: return emptyList()
        (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun usePreset(index: Int) {
        runCatching { equalizer?.usePreset(index.toShort()) }
    }

    @Synchronized
    fun enabled(): Boolean = runCatching { equalizer?.enabled == true }.getOrDefault(false)

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        effectsEnabled = enabled
        applyEnabledState()
    }

    @Synchronized
    private fun applyEnabledState() {
        runCatching { equalizer?.enabled = effectsEnabled }
        // Avoid enabling vendor bass/spatial DSP at zero strength: some devices
        // attenuate the whole signal when these processors are needlessly active.
        runCatching { bassBoost?.enabled = effectsEnabled && bassStrength > 0 }
        runCatching { virtualizer?.enabled = effectsEnabled && virtualizerStrength > 0 }
        // Volume compensation is independent from the EQ/bass/spatial master switch.
        // This keeps the gain control functional even when the equalizer itself is bypassed.
        runCatching { loudnessEnhancer?.setTargetGain(outputCompensationMb) }
        runCatching { loudnessEnhancer?.enabled = outputCompensationMb > 0 }
    }

    @Synchronized
    fun setBassStrength(strength: Int) {
        bassStrength = strength.coerceIn(0, 1000)
        runCatching { bassBoost?.setStrength(bassStrength.toShort()) }
        runCatching { bassBoost?.enabled = effectsEnabled && bassStrength > 0 }
    }

    @Synchronized
    fun setVirtualizerStrength(strength: Int) {
        virtualizerStrength = strength.coerceIn(0, 1000)
        runCatching { virtualizer?.setStrength(virtualizerStrength.toShort()) }
        runCatching { virtualizer?.enabled = effectsEnabled && virtualizerStrength > 0 }
    }

    @Synchronized
    fun setOutputCompensation(millibels: Int) {
        outputCompensationMb = millibels.coerceIn(0, 300)
        runCatching { loudnessEnhancer?.setTargetGain(outputCompensationMb) }
        runCatching { loudnessEnhancer?.enabled = outputCompensationMb > 0 }
    }
}
