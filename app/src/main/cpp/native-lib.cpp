
#include <jni.h>
#include <fstream>
#include <string>
#include <cstdint>

static uint16_t read16(const unsigned char* p) {
    return (uint16_t(p[0]) << 8) | uint16_t(p[1]);
}

static uint32_t read32(const unsigned char* p) {
    return (uint32_t(p[0]) << 24) |
           (uint32_t(p[1]) << 16) |
           (uint32_t(p[2]) << 8) |
           uint32_t(p[3]);
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_akbar_blackmidiplayer_MainActivity_nativeStatus(
    JNIEnv* env,
    jobject
) {
    return env->NewStringUTF(
        "Black MIDI C++ Engine V5.0 Ready"
    );
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_akbar_blackmidiplayer_MainActivity_nativeLoadMidi(
    JNIEnv* env,
    jobject,
    jstring path
) {
    const char* filePath = env->GetStringUTFChars(path, nullptr);

    std::ifstream file(filePath, std::ios::binary);

    env->ReleaseStringUTFChars(path, filePath);

    if (!file.is_open()) {
        return env->NewStringUTF("ERROR: File tidak bisa dibuka");
    }

    unsigned char header[14];

    file.read(reinterpret_cast<char*>(header), 14);

    if (file.gcount() != 14) {
        return env->NewStringUTF("ERROR: File terlalu pendek");
    }

    if (header[0] != 'M' ||
        header[1] != 'T' ||
        header[2] != 'h' ||
        header[3] != 'd') {
        return env->NewStringUTF("ERROR: Bukan file MIDI");
    }

    uint32_t headerLength = read32(header + 4);
    uint16_t format = read16(header + 8);
    uint16_t tracks = read16(header + 10);
    uint16_t division = read16(header + 12);

    if (headerLength < 6 || tracks == 0 || division == 0) {
        return env->NewStringUTF("ERROR: Header MIDI tidak valid");
    }

    std::string result =
        "MIDI HEADER VALID\n"
        "Format: " + std::to_string(format) +
        "\nTracks: " + std::to_string(tracks) +
        "\nTicks per quarter: " + std::to_string(division) +
        "\n\nC++ MIDI ENGINE READY";

    return env->NewStringUTF(result.c_str());
}
