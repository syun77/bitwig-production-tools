#pragma once

#include <filesystem>
#include <vector>

inline constexpr int modelSampleRate = 16000;

struct Audio {
    std::vector<float> samples;
    double duration;
};

Audio readAudio(const std::filesystem::path& path, bool (*cancelled)());
