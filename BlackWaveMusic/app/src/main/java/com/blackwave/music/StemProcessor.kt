package com.blackwave.music

import android.content.Context
import android.media.MediaCodec
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

object StemProcessor {
    private const val MODEL_URL = "https://huggingface.co/adefossez/HTDemucs-6s/resolve/3c5ee475be622df764938de97e4281a7b07ffa58/5c90dfd2.safetensors"
    private const val MODEL_SHA256 = "d2a1745f0744721f6b8ca5bf469b67c651ea5ed1b52998cab033b2158609d411"

    data class Result(val directory: File, val computeInfo: String)

    suspend fun separate(context: Context, source: Uri, fastMode: Boolean = true, onProgress: (Float, String) -> Unit): Result =
        withContext(Dispatchers.IO) {
            val root = File(context.filesDir, "blackwave-stems").apply { mkdirs() }
            val model = File(root, "htdemucs_6s.safetensors")
            if (!model.exists() || sha256(model) != MODEL_SHA256) {
                onProgress(0.02f, "Baixando modelo offline (55 MB)…")
                downloadModel(model) { p -> onProgress(0.02f + p * 0.18f, "Baixando modelo… ${(p * 100).toInt()}%") }
            }
            onProgress(0.21f, "Carregando modelo de seis fontes…")
            NativeEngine.loadModel(model.absolutePath)

            val work = File(root, "work-${System.currentTimeMillis()}").apply { mkdirs() }
            val raw = File(work, "input.f32")
            onProgress(0.23f, "Decodificando áudio…")
            val format = decodeToFloatPcm(context, source, raw)
            val prepared = File(work, "prepared.f32")
            NativeEngine.prepareInput(raw.absolutePath, format.first, format.second, prepared.absolutePath) { p, stage ->
                onProgress(0.30f + p * 0.10f, stage); true
            }
            raw.delete()

            val output = File(root, "separated-${System.currentTimeMillis()}").apply { mkdirs() }
            val memory = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val memoryInfo = android.app.ActivityManager.MemoryInfo().also { memory.getMemoryInfo(it) }
            val power = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power.currentThermalStatus
                else android.os.PowerManager.THERMAL_STATUS_NONE

            // Cada segmento Demucs consome aproximadamente 0,6 GB. Só aumentamos
            // o paralelismo quando há RAM realmente disponível, não pela RAM total.
            val availableRam = memoryInfo.availMem
            val segmentThreads = when {
                !fastMode -> 1
                thermalStatus >= android.os.PowerManager.THERMAL_STATUS_MODERATE -> 1
                availableRam >= 4L * 1024 * 1024 * 1024 -> 3
                availableRam >= 2L * 1024 * 1024 * 1024 -> 2
                else -> 1
            }
            val modeLabel = if (fastMode) "Rápido" else "Econômico"
            onProgress(0.42f, "Modo $modeLabel: IA local usando $segmentThreads segmento(s)…")
            NativeEngine.separate(
                prepared.absolutePath, output.absolutePath,
                selected = NativeEngine.SOURCES.toSet(),
                threads = segmentThreads, computeThreads = 0, gpu = true
            ) { p, stage -> onProgress(0.42f + p * 0.56f, stage); true }
            prepared.delete()
            createInstrumentalMix(output)
            work.deleteRecursively()
            onProgress(1f, "Separação concluída")
            Result(output, NativeEngine.computeInfo())
        }

    fun cancel() = NativeEngine.cancel()

    fun exportOutputs(context: Context, directory: File, song: LocalSong): List<StemTrack> {
        val files = directory.listFiles()?.filter { it.extension.equals("wav", true) } ?: return emptyList()
        val folder = safeFolderName("${song.title} - ${song.artist.ifBlank { "Artista desconhecido" }}")
        val tracks = mutableListOf<StemTrack>()
        files.sortedBy { it.name }.forEach { wavFile ->
            val mp3File = File(context.cacheDir, "blackwave-${System.nanoTime()}.mp3")
            try {
                Mp3Encoder.encodeWavToMp3(wavFile, mp3File, 320)
                val displayName = "BlackWave - ${safeFileName(song.title)} - ${wavFile.nameWithoutExtension}.mp3"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/BlackWave Stems/" + folder)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Não foi possível criar o arquivo exportado: $displayName")
                try {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        FileInputStream(mp3File).use { input -> input.copyTo(output) }
                    } ?: error("Não foi possível gravar o arquivo MP3 exportado.")
                    val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    context.contentResolver.update(uri, published, null, null)
                    tracks += StemTrack(wavFile.nameWithoutExtension, uri)
                    wavFile.delete()
                } catch (error: Exception) {
                    context.contentResolver.delete(uri, null, null)
                    throw error
                }
            } finally {
                mp3File.delete()
            }
        }
        return tracks
    }

    private fun sanitizeName(value: String, maxLength: Int, fallback: String): String =
        value.map { ch ->
            if (ch.code == 92 || ch in charArrayOf('/', ':', '*', '?', '"', '<', '>', '|')) '_' else ch
        }.joinToString("").trim().take(maxLength).ifBlank { fallback }

    private fun safeFolderName(value: String): String = sanitizeName(value, 70, "Separação")

    private fun safeFileName(value: String): String = sanitizeName(value, 45, "Música")


    private fun downloadModel(target: File, progress: (Float) -> Unit) {
        val temp = File(target.parentFile, target.name + ".part")
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000; readTimeout = 60000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "BlackWaveMusic/0.2")
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "Falha ao baixar modelo: HTTP ${connection.responseCode}" }
            val total = connection.contentLengthLong
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var received = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        output.write(buffer, 0, count); received += count
                        if (total > 0) progress((received.toDouble() / total).toFloat().coerceIn(0f, 1f))
                    }
                }
            }
            check(sha256(temp) == MODEL_SHA256) { "A verificação SHA-256 do modelo falhou." }
            if (!temp.renameTo(target)) { temp.copyTo(target, overwrite = true); temp.delete() }
        } finally { connection.disconnect(); temp.delete() }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun decodeToFloatPcm(context: Context, uri: Uri, target: File): Pair<Int, Int> {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: error("O arquivo selecionado não contém áudio.")
        extractor.selectTrack(track)
        val inputFormat = extractor.getTrackFormat(track)
        val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: error("Formato de áudio inválido.")
        val codec = MediaCodec.createDecoderByType(mime)
        var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
        var inputDone = false
        var outputDone = false
        codec.configure(inputFormat, null, null, 0)
        codec.start()
        try {
            FileOutputStream(target).use { file ->
                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(10000)
                        if (inputIndex >= 0) {
                            val buffer = codec.getInputBuffer(inputIndex)!!
                            buffer.clear()
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val info = MediaCodec.BufferInfo()
                    val outputIndex = codec.dequeueOutputBuffer(info, 10000)
                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val f = codec.outputFormat
                            sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (Build.VERSION.SDK_INT >= 24 && f.containsKey(MediaFormat.KEY_PCM_ENCODING))
                                pcmEncoding = f.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        outputIndex >= 0 -> {
                            val buffer = codec.getOutputBuffer(outputIndex)!!
                            if (info.size > 0) {
                                buffer.position(info.offset); buffer.limit(info.offset + info.size)
                                writeFloatPcm(buffer.slice().order(ByteOrder.LITTLE_ENDIAN), pcmEncoding, file)
                            }
                            outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(outputIndex, false)
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }; codec.release(); extractor.release()
        }
        return sampleRate to channels
    }

    private fun writeFloatPcm(input: ByteBuffer, encoding: Int, out: FileOutputStream) {
        val width = when (encoding) { AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4; AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3; AudioFormat.ENCODING_PCM_8BIT -> 1; else -> 2 }
        val count = input.remaining() / width
        val converted = ByteBuffer.allocate(count * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(count) {
            val sample = when (encoding) {
                AudioFormat.ENCODING_PCM_FLOAT -> input.float
                AudioFormat.ENCODING_PCM_32BIT -> (input.int.toDouble() / 2147483648.0).toFloat()
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                    val b0 = input.get().toInt() and 255
                    val b1 = input.get().toInt() and 255
                    val b2 = input.get().toInt()
                    var value = (b2 shl 16) or (b1 shl 8) or b0
                    if (value and 0x800000 != 0) value = value or -0x1000000
                    (value.toDouble() / 8388608.0).toFloat()
                }
                AudioFormat.ENCODING_PCM_8BIT -> ((input.get().toInt() and 255) - 128) / 128f
                else -> input.short / 32768f
            }
            converted.putFloat(sample.coerceIn(-1f, 1f))
        }
        out.write(converted.array())
    }

    private fun createInstrumentalMix(directory: File) {
        val sources = listOf("drums", "bass", "other", "guitar", "piano")
            .map { File(directory, "$it.wav") }.filter { it.exists() }
        if (sources.isEmpty()) return
        val pcm = sources.map { readWavPcm(it) }
        val samples = pcm.minOf { it.size / 2 }
        FileOutputStream(File(directory, "instrumental.wav")).use { out ->
            writeWavHeader(out, samples * 2)
            val sampleBuffer = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until samples) {
                var sum = 0
                pcm.forEach { bytes ->
                    val lo = bytes[i * 2].toInt() and 255
                    val hi = bytes[i * 2 + 1].toInt()
                    sum += (lo or (hi shl 8)).toShort().toInt()
                }
                sampleBuffer.clear(); sampleBuffer.putShort(sum.coerceIn(-32768, 32767).toShort())
                out.write(sampleBuffer.array())
            }
        }
    }

    private fun readWavPcm(file: File): ByteArray {
        val bytes = file.readBytes()
        require(bytes.size > 44 && String(bytes, 0, 4) == "RIFF") { "WAV inválido: ${file.name}" }
        return bytes.copyOfRange(44, bytes.size)
    }

    private fun writeWavHeader(out: FileOutputStream, dataBytes: Int) {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + dataBytes); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(2)
        h.putInt(44100); h.putInt(44100 * 4); h.putShort(4); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(dataBytes); out.write(h.array())
    }
}
