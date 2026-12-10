package com.blackwave.music

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer

/**
 * Audio effects attached to ExoPlayer's audio session.
 * Bass uses BassBoost plus the low EQ bands as a fallback for devices whose
 * vendor BassBoost implementation is missing or ineffective. BassBoost remains independently
 * enabled by its own slider, even when the EQ master switch is off.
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
    private val baseBandLevels = mutableMapOf<Int, Int>()

    @Synchronized
    fun attach(audioSessionId: Int) {
        release()
        if (audioSessionId <= 0) return
        runCatching { Equalizer(0, audioSessionId) }.onSuccess {
            equalizer = it
            baseBandLevels.clear()
            for (i in 0 until it.numberOfBands.toInt()) {
                baseBandLevels[i] = runCatching { it.getBandLevel(i.toShort()).toInt() }.getOrDefault(0)
            }
        }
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
        baseBandLevels.clear()
    }

    @Synchronized
    fun isAvailable(): Boolean = equalizer != null

    @Synchronized
    fun isVolumeCompensationAvailable(): Boolean = loudnessEnhancer != null

    @Synchronized
    fun outputCompensationMb(): Int = outputCompensationMb

    @Synchronized
    fun bassStrength(): Int = bassStrength

    @Synchronized
    fun virtualizerStrength(): Int = virtualizerStrength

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
        val eq = equalizer ?: return
        val bounded = level.coerceIn(bandLevelRange().first, bandLevelRange().second)
        baseBandLevels[index] = bounded
        runCatching { eq.setBandLevel(index.toShort(), (bounded + bassBandBoost()).coerceIn(bandLevelRange().first, bandLevelRange().second).toShort()) }
    }

    @Synchronized
    fun presetNames(): List<String> = runCatching {
        val eq = equalizer ?: return emptyList()
        (0 until eq.numberOfPresets).map { eq.getPresetName(it.toShort()) }
    }.getOrDefault(emptyList())

    @Synchronized
    fun usePreset(index: Int) {
        val eq = equalizer ?: return
        runCatching {
            eq.usePreset(index.toShort())
            baseBandLevels.clear()
            for (i in 0 until eq.numberOfBands.toInt()) {
                baseBandLevels[i] = eq.getBandLevel(i.toShort()).toInt()
            }
            applyBassToEqualizer()
        }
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
        runCatching { bassBoost?.enabled = bassStrength > 0 }
        runCatching { virtualizer?.enabled = effectsEnabled && virtualizerStrength > 0 }
        // Keep volume gain independent from the EQ master switch.
        runCatching { loudnessEnhancer?.setTargetGain(outputCompensationMb) }
        runCatching { loudnessEnhancer?.enabled = outputCompensationMb > 0 }
        applyBassToEqualizer()
    }

    @Synchronized
    fun setBassStrength(strength: Int) {
        bassStrength = strength.coerceIn(0, 1000)
        runCatching { bassBoost?.setStrength(bassStrength.toShort()) }
        runCatching { bassBoost?.enabled = bassStrength > 0 }
        applyBassToEqualizer()
    }

    @Synchronized
    private fun bassBandBoost(): Int = (bassStrength * 6).coerceIn(0, 600)

    @Synchronized
    private fun applyBassToEqualizer() {
        val eq = equalizer ?: return
        if (!effectsEnabled) return
        val bandCount = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
        if (bandCount <= 0) return
        val lowBands = (0 until bandCount).filter {
            runCatching { eq.getCenterFreq(it.toShort()) <= 250_000 }.getOrDefault(false)
        }.ifEmpty { listOf(0, 1.coerceAtMost(bandCount - 1)).distinct() }
        for (index in 0 until bandCount) {
            val base = baseBandLevels[index] ?: runCatching { eq.getBandLevel(index.toShort()).toInt() }.getOrDefault(0)
            val offset = if (index in lowBands) bassBandBoost() / lowBands.size else 0
            val range = bandLevelRange()
            runCatching { eq.setBandLevel(index.toShort(), (base + offset).coerceIn(range.first, range.second).toShort()) }
        }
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
