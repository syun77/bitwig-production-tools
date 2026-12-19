#include "audio.hpp"

#include <sndfile.h>

extern "C" {
#include <libswresample/swresample.h>
}

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <memory>
#include <stdexcept>

Audio readAudio(const std::filesystem::path& path, bool (*cancelled)()) {
    SF_INFO info{};
    const std::unique_ptr<SNDFILE, decltype(&sf_close)> file(sf_open(path.c_str(), SFM_READ, &info), sf_close);
    if (!file) {
        throw std::runtime_error(sf_strerror(nullptr));
    }
    const auto format = info.format & SF_FORMAT_TYPEMASK;
    const auto encoding = info.format & SF_FORMAT_SUBMASK;
    const bool pcm = encoding == SF_FORMAT_PCM_S8 || encoding == SF_FORMAT_PCM_U8
        || encoding == SF_FORMAT_PCM_16 || encoding == SF_FORMAT_PCM_24 || encoding == SF_FORMAT_PCM_32;
    const bool wav = format == SF_FORMAT_WAV || format == SF_FORMAT_WAVEX || format == SF_FORMAT_RF64;
    if (!(format == SF_FORMAT_FLAC || (format == SF_FORMAT_AIFF && pcm)
          || (wav && (pcm || encoding == SF_FORMAT_FLOAT || encoding == SF_FORMAT_DOUBLE)))) {
        throw std::runtime_error("Expected PCM WAV/AIFF, float WAV, or FLAC");
    }
    const auto maxFrames = static_cast<sf_count_t>(info.samplerate) * 600;
    if (info.samplerate <= 0 || info.frames <= 0 || info.frames > maxFrames
        || (info.channels != 1 && info.channels != 2)) {
        throw std::runtime_error("Expected up to 10 minutes of non-empty mono or stereo audio");
    }

    Audio audio{{}, static_cast<double>(info.frames) / info.samplerate};
    audio.samples.reserve(static_cast<std::size_t>(std::ceil(audio.duration * modelSampleRate)));
    AVChannelLayout mono = AV_CHANNEL_LAYOUT_MONO;
    SwrContext* context = nullptr;
    const auto release = [](SwrContext* value) { swr_free(&value); };
    const int configured = swr_alloc_set_opts2(&context, &mono, AV_SAMPLE_FMT_FLT, modelSampleRate,
        &mono, AV_SAMPLE_FMT_FLT, info.samplerate, 0, nullptr);
    const std::unique_ptr<SwrContext, decltype(release)> resampler(context, release);
    if (configured < 0 || swr_init(resampler.get()) < 0) {
        throw std::runtime_error("Could not initialize the audio resampler");
    }

    const auto convert = [&](const float* samples, int count) {
        const int capacity = swr_get_out_samples(resampler.get(), count);
        if (capacity < 0) {
            throw std::runtime_error("Could not size the resampler output");
        }
        const auto start = audio.samples.size();
        audio.samples.resize(start + std::max(capacity, 1));
        auto* out = reinterpret_cast<std::uint8_t*>(audio.samples.data() + start);
        const auto* in = reinterpret_cast<const std::uint8_t*>(samples);
        const int converted = swr_convert(resampler.get(), &out, std::max(capacity, 1),
            samples ? &in : nullptr, count);
        if (converted < 0) {
            throw std::runtime_error("Could not resample the audio");
        }
        audio.samples.resize(start + converted);
        return converted;
    };

    constexpr int blockSize = 4096;
    std::array<float, blockSize * 2> buffer;
    sf_count_t framesRead = 0;
    while (!cancelled()) {
        const auto count = sf_readf_float(file.get(), buffer.data(), blockSize);
        if (count == 0) {
            break;
        }
        framesRead += count;
        if (framesRead > maxFrames) {
            throw std::runtime_error("Audio exceeds the 10-minute limit");
        }
        for (int frame = 0; frame < count; ++frame) {
            const auto offset = frame * info.channels;
            const float left = buffer[offset];
            const float right = buffer[offset + info.channels - 1];
            if (!std::isfinite(left) || !std::isfinite(right)) {
                throw std::runtime_error("Audio contains non-finite samples");
            }
            buffer[frame] = left * 0.5f + right * 0.5f;
        }
        convert(buffer.data(), static_cast<int>(count));
    }
    if (cancelled()) {
        throw std::runtime_error("Cancelled");
    }
    if (sf_error(file.get()) != SF_ERR_NO_ERROR || framesRead != info.frames) {
        throw std::runtime_error("Incomplete or unreadable audio");
    }
    // Drain the delayed tail from the resampling filter.
    while (convert(nullptr, 0) > 0) {
    }
    // Very short input can be consumed by the resampling filter's startup delay.
    if (audio.samples.empty()) {
        audio.samples.resize(1);
    }
    return audio;
}
