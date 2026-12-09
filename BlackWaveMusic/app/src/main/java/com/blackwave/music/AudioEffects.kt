package com.blackwave.music

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer

/**
 * Audio effects are attached to ExoPlayer's audio session. The service owns the
 * lifetime; the UI only changes settings through this process-local controller.
 */
object AudioEffects {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    @Synchronized
    fun attach(audioSessionId: Int) {
        release()
        if (audioSessionId <= 0) return
        runCatching { Equalizer(0, audioSessionId) }.onSuccess { equalizer = it }
        runCatching { BassBoost(0, audioSessionId) }.onSuccess { bassBoost = it }
        runCatching { Virtualizer(0, audioSessionId) }.onSuccess { virtualizer = it }
    }

    @Synchronized
    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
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
        runCatching { equalizer?.enabled = enabled }
        runCatching { bassBoost?.enabled = enabled }
        runCatching { virtualizer?.enabled = enabled }
    }

    @Synchronized
    fun setBassStrength(strength: Int) {
        runCatching { bassBoost?.setStrength(strength.coerceIn(0, 1000).toShort()) }
    }

    @Synchronized
    fun setVirtualizerStrength(strength: Int) {
        runCatching { virtualizer?.setStrength(strength.coerceIn(0, 1000).toShort()) }
    }
}
