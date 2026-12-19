#pragma once

#include <muscriptor/note.hpp>

#include <filesystem>

std::size_t writeMidi(const std::filesystem::path& output, std::span<const msl::Note> notes,
    msl::InstrumentGroup instrument, double duration, double bpm, bool (*cancelled)());
