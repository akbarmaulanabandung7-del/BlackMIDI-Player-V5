
#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <deque>
#include <fstream>
#include <iomanip>
#include <map>
#include <sstream>
#include <string>
#include <vector>

struct Note {
    uint64_t startTick;
    uint64_t endTick;
    int pitch;
    int channel;
    int velocity;
    double startSeconds;
    double endSeconds;
};

struct PendingNote {
    uint64_t startTick;
    int pitch;
    int channel;
    int velocity;
};

struct TempoEvent {
    uint64_t tick;
    uint32_t microseconds;
    uint64_t order;
};

struct TempoSegment {
    uint64_t tick;
    long double seconds;
    uint32_t tempo;
};

static std::vector<Note> g_notes;

static uint16_t read16(const std::vector<uint8_t>& d, size_t p) {
    return (uint16_t(d[p]) << 8) | d[p + 1];
}

static uint32_t read32(const std::vector<uint8_t>& d, size_t p) {
    return (uint32_t(d[p]) << 24) |
           (uint32_t(d[p + 1]) << 16) |
           (uint32_t(d[p + 2]) << 8) |
           uint32_t(d[p + 3]);
}

static bool hasText(
    const std::vector<uint8_t>& d,
    size_t p,
    const char* s
) {
    return p + 4 <= d.size() &&
           d[p] == s[0] &&
           d[p + 1] == s[1] &&
           d[p + 2] == s[2] &&
           d[p + 3] == s[3];
}

static bool readVLQ(
    const std::vector<uint8_t>& data,
    size_t& pos,
    size_t end,
    uint32_t& value
) {
    value = 0;

    for (int i = 0; i < 4; ++i) {
        if (pos >= end) return false;

        uint8_t b = data[pos++];
        value = (value << 7) | (b & 0x7F);

        if ((b & 0x80) == 0) return true;
    }

    return false;
}

static bool parseTrack(
    const std::vector<uint8_t>& data,
    size_t begin,
    size_t end,
    int trackNumber,
    std::map<int, std::deque<PendingNote>>& active,
    std::vector<TempoEvent>& tempos,
    uint64_t& noteOnCount,
    uint64_t& lastTick,
    uint64_t& order,
    int& minPitch,
    int& maxPitch,
    std::string& error
) {
    size_t pos = begin;
    uint64_t tick = 0;
    uint8_t runningStatus = 0;

    while (pos < end) {
        uint32_t delta = 0;

        if (!readVLQ(data, pos, end, delta)) {
            error = "Invalid MIDI delta time";
            return false;
        }

        tick += delta;
        lastTick = std::max(lastTick, tick);

        if (pos >= end) break;

        uint8_t first = data[pos++];
        uint8_t status = 0;
        uint8_t data1 = 0;
        bool hasData1 = false;

        if (first & 0x80) {
            status = first;
        } else {
            if (runningStatus == 0) {
                error = "Invalid MIDI running status";
                return false;
            }

            status = runningStatus;
            data1 = first;
            hasData1 = true;
        }

        // Meta events
        if (status == 0xFF) {
            runningStatus = 0;

            if (pos >= end) {
                error = "Incomplete MIDI meta event";
                return false;
            }

            uint8_t type = data[pos++];
            uint32_t length = 0;

            if (!readVLQ(data, pos, end, length) ||
                length > end - pos) {
                error = "Invalid MIDI meta event length";
                return false;
            }

            if (type == 0x51 && length == 3) {
                uint32_t tempo =
                    (uint32_t(data[pos]) << 16) |
                    (uint32_t(data[pos + 1]) << 8) |
                    uint32_t(data[pos + 2]);

                if (tempo > 0) {
                    tempos.push_back({tick, tempo, order++});
                }
            }

            pos += length;
            continue;
        }

        // SysEx events
        if (status == 0xF0 || status == 0xF7) {
            runningStatus = 0;

            uint32_t length = 0;

            if (!readVLQ(data, pos, end, length) ||
                length > end - pos) {
                error = "Invalid MIDI SysEx length";
                return false;
            }

            pos += length;
            continue;
        }

        // Channel events
        if (status >= 0x80 && status <= 0xEF) {
            runningStatus = status;

            int command = status & 0xF0;
            int channel = status & 0x0F;

            int dataLength =
                (command == 0xC0 || command == 0xD0) ? 1 : 2;

            if (!hasData1) {
                if (pos >= end) {
                    error = "Incomplete MIDI channel event";
                    return false;
                }

                data1 = data[pos++];
            }

            uint8_t data2 = 0;

            if (dataLength == 2) {
                if (pos >= end) {
                    error = "Incomplete MIDI channel data";
                    return false;
                }

                data2 = data[pos++];
            }

            int pitch = data1 & 0x7F;

            bool noteOn = command == 0x90 && data2 > 0;
            bool noteOff =
                command == 0x80 ||
                (command == 0x90 && data2 == 0);

            int key =
                (trackNumber * 16 + channel) * 128 + pitch;

            if (noteOn) {
                active[key].push_back({
                    tick,
                    pitch,
                    channel,
                    int(data2)
                });

                noteOnCount++;
                minPitch = std::min(minPitch, pitch);
                maxPitch = std::max(maxPitch, pitch);
            }

            if (noteOff) {
                auto it = active.find(key);

                if (it != active.end() && !it->second.empty()) {
                    PendingNote pending = it->second.front();
                    it->second.pop_front();

                    g_notes.push_back({
                        pending.startTick,
                        tick,
                        pending.pitch,
                        pending.channel,
                        pending.velocity,
                        0.0,
                        0.0
                    });

                    if (it->second.empty()) {
                        active.erase(it);
                    }
                }
            }

            continue;
        }

        // Other system events
        runningStatus = 0;

        int systemLength = 0;

        if (status == 0xF1 || status == 0xF3) {
            systemLength = 1;
        } else if (status == 0xF2) {
            systemLength = 2;
        }

        if (systemLength > int(end - pos)) {
            error = "Incomplete MIDI system event";
            return false;
        }

        pos += systemLength;
    }

    return true;
}

static long double tickToSeconds(
    uint64_t tick,
    const std::vector<TempoSegment>& segments,
    uint16_t division
) {
    auto it = std::upper_bound(
        segments.begin(),
        segments.end(),
        tick,
        [](uint64_t value, const TempoSegment& segment) {
            return value < segment.tick;
        }
    );

    if (it != segments.begin()) --it;

    return it->seconds +
        (long double)(tick - it->tick) * it->tempo /
        ((long double)division * 1000000.0L);
}

static std::string parseMidiFile(const std::string& path) {
    g_notes.clear();

    std::vector<uint8_t> data;

    {
        std::ifstream file(path, std::ios::binary);

        if (!file) return "ERROR: Cannot open MIDI file";

        file.seekg(0, std::ios::end);
        std::streamsize size = file.tellg();

        if (size < 14 || size > 100 * 1024 * 1024) {
            return "ERROR: Invalid MIDI file size";
        }

        file.seekg(0, std::ios::beg);
        data.resize(static_cast<size_t>(size));

        if (!file.read(
            reinterpret_cast<char*>(data.data()), size
        )) {
            return "ERROR: Cannot read MIDI file";
        }
    }

    if (!hasText(data, 0, "MThd")) {
        return "ERROR: MIDI header not found";
    }

    uint32_t headerLength = read32(data, 4);

    if (headerLength < 6 || headerLength > data.size() - 8) {
        return "ERROR: Invalid MIDI header length";
    }

    uint16_t format = read16(data, 8);
    uint16_t trackCount = read16(data, 10);
    uint16_t division = read16(data, 12);

    if (format > 2 || trackCount == 0 || division == 0) {
        return "ERROR: Unsupported MIDI header";
    }

    if (division & 0x8000) {
        return "ERROR: SMPTE time division not supported";
    }

    size_t pos = 8 + headerLength;

    std::map<int, std::deque<PendingNote>> active;
    std::vector<TempoEvent> tempos;

    uint64_t noteOnCount = 0;
    uint64_t lastTick = 0;
    uint64_t order = 0;

    int minPitch = 128;
    int maxPitch = -1;
    int parsedTracks = 0;

    std::string error;

    for (int track = 0; track < trackCount; ++track) {
        while (pos + 8 <= data.size() &&
               !hasText(data, pos, "MTrk")) {
            uint32_t chunkLength = read32(data, pos + 4);

            if (chunkLength > data.size() - pos - 8) {
                return "ERROR: Invalid MIDI chunk length";
            }

            pos += 8 + chunkLength;
        }

        if (!hasText(data, pos, "MTrk")) {
            return "ERROR: MIDI track chunk missing";
        }

        uint32_t trackLength = read32(data, pos + 4);
        size_t trackBegin = pos + 8;

        if (trackLength > data.size() - trackBegin) {
            return "ERROR: MIDI track incomplete";
        }

        size_t trackEnd = trackBegin + trackLength;

        if (!parseTrack(
            data,
            trackBegin,
            trackEnd,
            track,
            active,
            tempos,
            noteOnCount,
            lastTick,
            order,
            minPitch,
            maxPitch,
            error
        )) {
            g_notes.clear();
            return "ERROR: " + error;
        }

        parsedTracks++;
        pos = trackEnd;
    }

    // Close notes that have no matching Note Off.
    for (auto& entry : active) {
        for (const auto& pending : entry.second) {
            g_notes.push_back({
                pending.startTick,
                std::max(pending.startTick, lastTick),
                pending.pitch,
                pending.channel,
                pending.velocity,
                0.0,
                0.0
            });
        }
    }

    if (noteOnCount == 0) {
        return "ERROR: No MIDI notes found";
    }

    // Sort tempo changes by tick and original event order.
    std::sort(
        tempos.begin(),
        tempos.end(),
        [](const TempoEvent& a, const TempoEvent& b) {
            if (a.tick != b.tick) return a.tick < b.tick;
            return a.order < b.order;
        }
    );

    // Build a fast tick-to-seconds conversion map.
    std::vector<TempoSegment> segments;
    segments.push_back({0, 0.0L, 500000});

    for (const auto& tempo : tempos) {
        TempoSegment& last = segments.back();

        if (tempo.tick == last.tick) {
            last.tempo = tempo.microseconds;
            continue;
        }

        long double newSeconds =
            last.seconds +
            (long double)(tempo.tick - last.tick) *
            last.tempo /
            ((long double)division * 1000000.0L);

        segments.push_back({
            tempo.tick,
            newSeconds,
            tempo.microseconds
        });
    }

    for (auto& note : g_notes) {
        note.startSeconds = (double)tickToSeconds(
            note.startTick, segments, division
        );

        note.endSeconds = (double)tickToSeconds(
            note.endTick, segments, division
        );
    }

    std::sort(
        g_notes.begin(),
        g_notes.end(),
        [](const Note& a, const Note& b) {
            if (a.startSeconds != b.startSeconds) {
                return a.startSeconds < b.startSeconds;
            }
            return a.pitch < b.pitch;
        }
    );

    long double duration = tickToSeconds(
        lastTick, segments, division
    );

    std::ostringstream out;

    out << "FULL MIDI NOTE PARSE SUCCESS\n";
    out << "Format: " << format << "\n";
    out << "Tracks: " << parsedTracks << "\n";
    out << "Ticks per quarter: " << division << "\n";
    out << "Note On events: " << noteOnCount << "\n";
    out << "Paired notes: " << g_notes.size() << "\n";
    out << "Pitch range: " << minPitch << " - " << maxPitch << "\n";
    out << "Unique pitch count: " << maxPitch - minPitch + 1 << "\n";
    out << "Duration: " << std::fixed << std::setprecision(3)
        << (double)duration << " seconds\n\n";
    out << "C++ NOTE DATA ENGINE V5.2 READY";

    return out.str();
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_akbar_blackmidiplayer_MainActivity_nativeStatus(
    JNIEnv* env,
    jobject
) {
    return env->NewStringUTF("Black MIDI C++ Engine V5.2 Ready");
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_akbar_blackmidiplayer_MainActivity_nativeLoadMidi(
    JNIEnv* env,
    jobject,
    jstring path
) {
    if (path == nullptr) {
        return env->NewStringUTF("ERROR: Empty MIDI path");
    }

    const char* chars = env->GetStringUTFChars(path, nullptr);

    if (chars == nullptr) {
        return env->NewStringUTF("ERROR: Cannot read file path");
    }

    std::string filePath(chars);
    env->ReleaseStringUTFChars(path, chars);

    std::string result = parseMidiFile(filePath);

    return env->NewStringUTF(result.c_str());
}

// Return note data as:
// [start seconds, end seconds, pitch, channel, velocity, ...]
extern "C"
JNIEXPORT jfloatArray JNICALL
Java_com_akbar_blackmidiplayer_MainActivity_nativeGetNotes(
    JNIEnv* env,
    jobject
) {
    const size_t valuesPerNote = 5;
    size_t totalValues = g_notes.size() * valuesPerNote;

    if (totalValues > 2147483647) {
        return nullptr;
    }

    jfloatArray result = env->NewFloatArray(
        static_cast<jsize>(totalValues)
    );

    if (result == nullptr) return nullptr;

    std::vector<jfloat> values;
    values.reserve(totalValues);

    for (const auto& note : g_notes) {
        values.push_back(static_cast<jfloat>(note.startSeconds));
        values.push_back(static_cast<jfloat>(note.endSeconds));
        values.push_back(static_cast<jfloat>(note.pitch));
        values.push_back(static_cast<jfloat>(note.channel));
        values.push_back(static_cast<jfloat>(note.velocity));
    }

    if (!values.empty()) {
        env->SetFloatArrayRegion(
            result,
            0,
            static_cast<jsize>(values.size()),
            values.data()
        );
    }

    return result;
}
