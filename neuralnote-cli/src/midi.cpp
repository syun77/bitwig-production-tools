#include "midi.hpp"

#include <algorithm>
#include <array>
#include <cerrno>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <stdexcept>
#include <system_error>
#include <tuple>
#include <vector>
#include <unistd.h>

namespace {
constexpr int ppq = 960;
using Bytes = std::vector<std::uint8_t>;

void appendBigEndian(Bytes& bytes, std::uint32_t value, int width) {
    for (int index = width - 1; index >= 0; --index) {
        bytes.push_back(static_cast<std::uint8_t>(value >> (8 * index)));
    }
}

void appendDelta(Bytes& bytes, std::uint32_t delta) {
    std::array<std::uint8_t, 4> encoded;
    auto at = encoded.end();
    *--at = delta & 0x7f;
    while ((delta >>= 7) != 0) {
        *--at = (delta & 0x7f) | 0x80;
    }
    bytes.insert(bytes.end(), at, encoded.end());
}

struct Note {
    int pitch;
    int start;
    int end;
};

struct Event {
    int tick;
    bool noteOn;
    int pitch;
};

struct TemporaryFile {
    std::string name;
    ~TemporaryFile() {
        if (!name.empty()) {
            unlink(name.c_str());
        }
    }
};

bool publish(const std::filesystem::path& output, const Bytes& bytes, bool (*cancelled)()) {
    TemporaryFile temporary{(output.parent_path() / ".neuralnote-XXXXXX").string()};
    const int fd = mkstemp(temporary.name.data());
    if (fd < 0) {
        const int error = errno;
        temporary.name.clear();
        throw std::system_error(error, std::generic_category(), "Creating temporary MIDI");
    }

    auto* stream = fdopen(fd, "wb");
    if (!stream) {
        const int error = errno;
        close(fd);
        throw std::system_error(error, std::generic_category(), "Opening temporary MIDI");
    }
    const auto written = std::fwrite(bytes.data(), 1, bytes.size(), stream);
    const int closed = std::fclose(stream);
    if (written != bytes.size() || closed != 0) {
        throw std::runtime_error("Could not finish writing the MIDI file");
    }
    if (cancelled()) {
        return false;
    }
    // Publish a complete file without replacing a destination created by another process.
    if (link(temporary.name.c_str(), output.c_str()) != 0) {
        throw std::system_error(errno, std::generic_category(), "Publishing MIDI");
    }
    return true;
}
} // namespace

std::size_t writeMidi(const std::filesystem::path& output, std::span<const msl::Note> notes,
    msl::InstrumentGroup instrument, double duration, double bpm, bool (*cancelled)()) {
    const auto tick = [bpm](double seconds) {
        return static_cast<int>(std::lround(seconds * bpm * ppq / 60));
    };

    std::vector<Note> ticks;
    for (const auto& note : notes) {
        if (msl::instrumentGroupFor(note.program) != instrument || note.pitch < 0 || note.pitch > 127
            || !std::isfinite(note.onset) || !std::isfinite(note.offset)) {
            continue;
        }
        const double start = std::clamp(note.onset, 0.0, duration);
        const double end = std::clamp(note.offset, 0.0, duration);
        if (end > start) {
            const int first = tick(start);
            ticks.push_back({note.pitch, first, std::max(first + 1, tick(end))});
        }
    }
    std::ranges::sort(ticks, {}, [](const Note& note) { return std::tuple(note.pitch, note.start, -note.end); });
    const auto duplicates = std::ranges::unique(ticks, {}, [](const Note& note) {
        return std::pair(note.pitch, note.start);
    });
    ticks.erase(duplicates.begin(), ticks.end());
    if (ticks.empty() || cancelled()) {
        return 0;
    }

    std::vector<Event> events;
    events.reserve(ticks.size() * 2);
    for (std::size_t i = 0; i < ticks.size(); ++i) {
        const auto& note = ticks[i];
        const int end = i + 1 < ticks.size() && ticks[i + 1].pitch == note.pitch
            ? std::min(note.end, ticks[i + 1].start) : note.end;
        events.push_back({note.start, true, note.pitch});
        events.push_back({end, false, note.pitch});
    }
    std::ranges::sort(events, {}, [](const Event& event) { return std::tuple(event.tick, event.noteOn, event.pitch); });

    Bytes track{0, 0xff, 0x51, 3};
    appendBigEndian(track, static_cast<std::uint32_t>(std::lround(60000000 / bpm)), 3);
    const int channel = instrument == msl::InstrumentGroup::Drums ? 9 : 0;
    int previous = 0;
    for (const auto& event : events) {
        appendDelta(track, event.tick - previous);
        track.push_back(static_cast<std::uint8_t>((event.noteOn ? 0x90 : 0x80) | channel));
        track.push_back(static_cast<std::uint8_t>(event.pitch));
        track.push_back(event.noteOn ? 100 : 0);
        previous = event.tick;
    }
    track.insert(track.end(), {0, 0xff, 0x2f, 0});

    Bytes file{'M', 'T', 'h', 'd'};
    appendBigEndian(file, 6, 4);
    appendBigEndian(file, 0, 2);
    appendBigEndian(file, 1, 2);
    appendBigEndian(file, ppq, 2);
    file.insert(file.end(), {'M', 'T', 'r', 'k'});
    appendBigEndian(file, static_cast<std::uint32_t>(track.size()), 4);
    file.insert(file.end(), track.begin(), track.end());
    return publish(output, file, cancelled) ? ticks.size() : 0;
}
