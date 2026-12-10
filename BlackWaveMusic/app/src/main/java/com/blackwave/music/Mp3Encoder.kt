package com.blackwave.music

import java.io.File

object Mp3Encoder {
    init { System.loadLibrary("blackwave_mp3") }

    @JvmStatic
    private external fun nativeEncodeWavToMp3(inputPath: String, outputPath: String, bitrateKbps: Int): String

    fun encodeWavToMp3(input: File, output: File, bitrateKbps: Int = 320) {
        require(bitrateKbps == 320) { "O BlackWave exporta MP3 em 320 kbps." }
        output.parentFile?.mkdirs()
        val error = nativeEncodeWavToMp3(input.absolutePath, output.absolutePath, bitrateKbps)
        check(error.isBlank()) { error }
        check(output.exists() && output.length() > 0L) { "O arquivo MP3 gerado está vazio." }
    }
}
