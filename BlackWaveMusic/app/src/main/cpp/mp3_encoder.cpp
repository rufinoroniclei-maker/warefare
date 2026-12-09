#include <jni.h>
#include <lame.h>
#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <string>
#include <vector>

namespace {
uint16_t readU16(const unsigned char* p) {
    return static_cast<uint16_t>(p[0] | (static_cast<uint16_t>(p[1]) << 8));
}
uint32_t readU32(const unsigned char* p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}

std::string encodeWav(const std::string& inputPath, const std::string& outputPath, int bitrate) {
    std::ifstream in(inputPath, std::ios::binary);
    if (!in) return "Não foi possível abrir o WAV de origem.";
    unsigned char riff[12];
    if (!in.read(reinterpret_cast<char*>(riff), sizeof(riff)) ||
        std::memcmp(riff, "RIFF", 4) != 0 || std::memcmp(riff + 8, "WAVE", 4) != 0)
        return "O arquivo de origem não é um WAV RIFF válido.";

    int channels = 0, sampleRate = 0, bitsPerSample = 0, audioFormat = 0;
    uint32_t dataSize = 0;
    std::streampos dataPosition = std::streampos(-1);
    while (in && !in.eof()) {
        unsigned char header[8];
        if (!in.read(reinterpret_cast<char*>(header), sizeof(header))) break;
        const uint32_t size = readU32(header + 4);
        const std::streampos position = in.tellg();
        if (std::memcmp(header, "fmt ", 4) == 0) {
            if (size < 16) return "Cabeçalho WAV inválido.";
            unsigned char fmt[16];
            if (!in.read(reinterpret_cast<char*>(fmt), sizeof(fmt))) return "Não foi possível ler o formato WAV.";
            audioFormat = readU16(fmt);
            channels = readU16(fmt + 2);
            sampleRate = static_cast<int>(readU32(fmt + 4));
            bitsPerSample = readU16(fmt + 14);
        } else if (std::memcmp(header, "data", 4) == 0) {
            dataPosition = position;
            dataSize = size;
        }
        in.seekg(position + static_cast<std::streamoff>(size + (size & 1U)));
        if (dataPosition != std::streampos(-1) && channels > 0) break;
    }
    if (dataPosition == std::streampos(-1) || dataSize == 0) return "O WAV não contém dados de áudio.";
    if (audioFormat != 1 || bitsPerSample != 16 || (channels != 1 && channels != 2))
        return "Formato WAV não suportado: esperado PCM de 16 bits, mono ou estéreo.";
    if (sampleRate < 8000 || sampleRate > 96000) return "Taxa de amostragem WAV inválida.";

    lame_t encoder = lame_init();
    if (!encoder) return "Não foi possível iniciar o codificador MP3.";
    lame_set_in_samplerate(encoder, sampleRate);
    lame_set_num_channels(encoder, channels);
    lame_set_out_samplerate(encoder, 44100);
    lame_set_brate(encoder, bitrate);
    lame_set_VBR(encoder, vbr_off);
    lame_set_quality(encoder, 2);
    if (lame_init_params(encoder) < 0) {
        lame_close(encoder);
        return "O codificador LAME não aceitou os parâmetros MP3.";
    }

    in.clear();
    in.seekg(dataPosition);
    std::ofstream out(outputPath, std::ios::binary | std::ios::trunc);
    if (!out) {
        lame_close(encoder);
        return "Não foi possível criar o arquivo MP3.";
    }

    constexpr int framesPerChunk = 8192;
    std::vector<short> pcm(static_cast<size_t>(framesPerChunk) * channels);
    std::vector<unsigned char> mp3(static_cast<size_t>(framesPerChunk) * 5 / 4 + 7200);
    uint32_t remaining = dataSize;
    while (remaining >= static_cast<uint32_t>(channels * 2)) {
        const uint32_t maxBytes = static_cast<uint32_t>(pcm.size() * sizeof(short));
        const uint32_t requested = std::min(remaining, maxBytes);
        const uint32_t aligned = requested - requested % static_cast<uint32_t>(channels * 2);
        if (aligned == 0) break;
        in.read(reinterpret_cast<char*>(pcm.data()), aligned);
        if (static_cast<uint32_t>(in.gcount()) != aligned) {
            out.close(); std::remove(outputPath.c_str()); lame_close(encoder);
            return "Falha ao ler os dados PCM do WAV.";
        }
        remaining -= aligned;
        const int frames = static_cast<int>(aligned / (channels * 2));
        const int encoded = channels == 2
            ? lame_encode_buffer_interleaved(encoder, pcm.data(), frames, mp3.data(), static_cast<int>(mp3.size()))
            : lame_encode_buffer(encoder, pcm.data(), pcm.data(), frames, mp3.data(), static_cast<int>(mp3.size()));
        if (encoded < 0) {
            out.close(); std::remove(outputPath.c_str()); lame_close(encoder);
            return "Erro durante a codificação MP3.";
        }
        if (encoded > 0) out.write(reinterpret_cast<const char*>(mp3.data()), encoded);
        if (!out) {
            out.close(); std::remove(outputPath.c_str()); lame_close(encoder);
            return "Falha ao gravar o arquivo MP3.";
        }
    }
    const int flushed = lame_encode_flush(encoder, mp3.data(), static_cast<int>(mp3.size()));
    if (flushed < 0) {
        out.close(); std::remove(outputPath.c_str()); lame_close(encoder);
        return "Falha ao finalizar a codificação MP3.";
    }
    if (flushed > 0) out.write(reinterpret_cast<const char*>(mp3.data()), flushed);
    out.flush();
    const bool ok = out.good();
    out.close();
    lame_close(encoder);
    if (!ok) {
        std::remove(outputPath.c_str());
        return "Falha ao finalizar o arquivo MP3.";
    }
    return "";
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_blackwave_music_Mp3Encoder_nativeEncodeWavToMp3(
    JNIEnv* env, jclass, jstring inputPath, jstring outputPath, jint bitrateKbps) {
    if (inputPath == nullptr || outputPath == nullptr) return env->NewStringUTF("Caminho de arquivo inválido.");
    const char* input = env->GetStringUTFChars(inputPath, nullptr);
    const char* output = env->GetStringUTFChars(outputPath, nullptr);
    if (input == nullptr || output == nullptr) {
        if (input != nullptr) env->ReleaseStringUTFChars(inputPath, input);
        if (output != nullptr) env->ReleaseStringUTFChars(outputPath, output);
        return env->NewStringUTF("Não foi possível acessar os caminhos dos arquivos.");
    }
    const std::string error = encodeWav(input, output, static_cast<int>(bitrateKbps));
    env->ReleaseStringUTFChars(inputPath, input);
    env->ReleaseStringUTFChars(outputPath, output);
    return env->NewStringUTF(error.c_str());
}
