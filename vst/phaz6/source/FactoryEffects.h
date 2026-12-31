// PHAZ6 factory effects — GPL-3.0
#pragma once
#include <algorithm>
#include <array>
#include <cstdint>
#include <iterator>

namespace FactoryEffects {
// Phaz6Effects knob order followed by Harmonizer mode.
using Levels = std::array<int,13>;
inline constexpr Levels neutral{0,0,0,0,0,0,0,0,0,0,50,50,0};
struct Preset { uint64_t voice; Levels levels; int decay; };
inline constexpr Preset presets[] = {
#include "FactoryEffects.inc"
};

// FNV-1a of the packed SYX voice, independent of file name and slot.
inline const Preset* lookup(const char* packed) {
    uint64_t id=14695981039346656037ULL;
    for(int i=0;i<128;++i) id=(id ^ static_cast<uint8_t>(packed[i]))*1099511628211ULL;
    auto end=std::end(presets);
    auto it=std::lower_bound(std::begin(presets),end,id,
        [](const Preset& p,uint64_t key){ return p.voice<key; });
    return it!=end && it->voice==id ? it : nullptr;
}
}
