// PHAZ6 factory Keys — GPL-3.0
#pragma once
#include <array>
#include <cstdint>

namespace KeysEffects {
using Levels = std::array<int,4>;
struct Preset { uint64_t voice; Levels levels; };
// FNV-1a of all 128 packed voice bytes, then distortion, chorus, delay, reverb (%).
// SynprezFM bank and slot in the comments are one-based.
inline constexpr Preset presets[] = {
    {0xac3129508ec72f9fULL, {0, 5, 0, 19}}, // 01/01 PIANO   3
    {0x9dd6af68f20fe3ddULL, {0, 3, 0, 14}}, // 01/02 HARPSICH 1
    {0x2796bf3154f50427ULL, {3, 32, 4, 18}}, // 01/13 rhodos
    {0x3731acb530224ebbULL, {7, 12, 0, 9}}, // 01/26 CLAVERQUAN
    {0x331437a2b98ea432ULL, {4, 20, 7, 12}}, // 01/32 SYN CLAVCN
    {0x227f3c281edb74d1ULL, {5, 24, 0, 17}}, // 02/08 SYNORGANJL
    {0x2e1ad22f3923cbe5ULL, {2, 28, 3, 21}}, // 02/16 FmRhodes18
    {0x48665d82c1f850cbULL, {0, 24, 4, 20}}, // 02/24 E.-PIANO
    {0x0ce9046055d3baf6ULL, {4, 18, 0, 15}}, // 02/28 E.ORGAN 2
    {0x2c5c0e3b4f90cfadULL, {14, 6, 0, 6}}, // 02/29 POWERCLAV
    {0x078ba0b1260dc344ULL, {0, 25, 12, 19}}, // 02/32 KEYSYNTS-A
    {0xe0aca7aa6bb84c9dULL, {0, 0, 4, 10}}, // 03/23 Claves
    {0x7d3b65ad41e73370ULL, {0, 16, 14, 21}}, // 03/24 STEEL KEY
    {0xbc371a58f9ce66b5ULL, {2, 21, 6, 17}}, // 03/30 T-E.Piano2
    {0x3e5a2ceb18213594ULL, {0, 4, 0, 37}}, // 04/09 PipeOrgan
    {0x0cd516ae3ebb04bdULL, {0, 9, 8, 24}}, // 04/11 Tree piano
    {0xc55deb4a99493c00ULL, {4, 27, 2, 16}}, // 04/23 -RHODES-
    {0x9fae392e563b4d6eULL, {8, 13, 0, 7}}, // 05/18 FULL  CLAV
    {0xf5dbb8cc99f0ec9aULL, {4, 21, 0, 19}}, // 05/20 OCTORGAN
    {0xbe125dc38ab64e35ULL, {6, 5, 3, 7}}, // 05/26 PERC-CLAV2
    {0xb95df8bec56909ceULL, {5, 19, 0, 13}}, // 05/31 PIANET
    {0x3ef10e35c6f4b638ULL, {3, 4, 0, 11}}, // 06/07 Tack Piano
    {0x9280917bb6663b07ULL, {2, 23, 10, 16}}, // 06/18 KINKEYS
    {0x291d5558109c6fecULL, {0, 14, 9, 25}}, // 06/24 WET PIANO
    {0xb303b94bde24bad4ULL, {6, 22, 0, 14}}, // 07/10 .ORGAN 5 c
    {0xdb8defd74f16029cULL, {3, 12, 12, 15}}, // 07/14 Plookey2
    {0xd06eb49452a66d5cULL, {7, 18, 0, 11}}, // 07/29 Shorgan
    {0x0756305369c62db1ULL, {3, 29, 10, 18}}, // 08/01 DL RHODES4
    {0x386b22c4c24c5549ULL, {0, 4, 0, 17}}, // 08/18 PIANO    2
    {0x72f5ceb91491ba4eULL, {0, 6, 0, 18}}, // 08/29 HARPSICH 4
    {0xe87b8c3629333aa0ULL, {0, 3, 0, 20}}, // 09/18 PIANO 1 V
    {0x9d9d736998c4abb8ULL, {5, 9, 9, 10}}, // 10/05 ClaviPluck
    {0x707e1e06bba1d9a4ULL, {9, 6, 0, 8}}, // 12/08 Clavinet50
    {0x20d17c7e76999b4bULL, {7, 4, 0, 5}}, // 12/32 MutedClavY
    {0xba4836dadd16406dULL, {0, 17, 5, 18}}, // 13/11 Modd Piano
    {0xf405493e884d4bf9ULL, {1, 25, 5, 19}}, // 13/15 EPIANO 9
    {0x95be5a5e953ae9a0ULL, {0, 13, 4, 20}}, // 13/21 FM PIANO A
    {0x8a7416737a96f905ULL, {0, 4, 0, 15}}, // 14/20 HARPSIC 1
    {0x94c21b2773f80ddaULL, {3, 26, 0, 17}}, // 15/04 E.Piano 44
    {0xc3b8e3893df9cb85ULL, {8, 8, 0, 9}}, // 15/18 CLAV    2
    {0x84530e24ec6966e1ULL, {1, 21, 3, 22}}, // 15/25 CLAVI*STRG
    {0xb2e7ad8bdee6e106ULL, {1, 22, 0, 15}}, // 16/29 HARSH RHOD
    {0x8d4926edfd98709bULL, {0, 2, 0, 17}}, // 16/30 HARPSI I
    {0x29b7319447d18255ULL, {0, 12, 19, 29}}, // 17/09 PIANOdrops
    {0xe384cc0b0214dcf5ULL, {2, 22, 5, 18}}, // 17/24 EPiano B
    {0xfd488600fa2f7a15ULL, {0, 3, 0, 16}}, // 18/01 dtunPiano
    {0xa404d5027dc6ecedULL, {3, 26, 6, 20}}, // 18/12 SPELECPIAN
    {0xfb59774a1c997564ULL, {0, 0, 0, 8}}, // 18/19 Clave-Drum
    {0x9cdc646be287c298ULL, {0, 5, 0, 16}}, // 19/30 HARPSI 4
    {0x822bf4eac385bdc8ULL, {5, 18, 4, 14}}, // 20/20 COMBO KEYS
    {0xd6b862949cef1139ULL, {13, 17, 0, 12}}, // 20/26 ROCK ORGAN
    {0xf969bf28d33e8d94ULL, {8, 23, 0, 13}}, // 21/06 60-S ORGAN
    {0x47b25a48a7e21aeeULL, {4, 15, 8, 13}}, // 21/15 > PPGCLAV4
    {0x7ff64ecba5855701ULL, {10, 5, 0, 7}}, // 21/23 Clavinet
    {0x79df8179159a7786ULL, {5, 11, 4, 12}}, // 22/04 CLAV.TOOTS
    {0x6df9973df60c5696ULL, {3, 20, 0, 18}}, // 22/18 ORGAN   -
    {0x83c5610ad04fc731ULL, {1, 27, 4, 18}}, // 22/27 EPIANO 10
    {0x7e65eb95b55c3df0ULL, {11, 8, 0, 6}}, // 23/07 STEVI CLAV
    {0x8aa597ff72de80d4ULL, {0, 36, 9, 32}}, // 23/18 RHODES PAD
    {0x1e1ed1b09727c34aULL, {0, 31, 17, 34}}, // 23/26 ArcticKeys
    {0xc31355fba894b79bULL, {7, 9, 0, 8}}, // 23/27 CLAVINET 5
    {0x25b0921b704e1b2bULL, {1, 14, 5, 16}}, // 23/28 ELECHARPSI
    {0xfe34f832986f7cafULL, {3, 30, 2, 16}}, // 24/05 Dyno*Piano
    {0xf7a0d654797ab658ULL, {2, 6, 5, 14}}, // 25/07 PrprdPianY
    {0xe6b7706328990113ULL, {6, 24, 0, 16}}, // 25/11 E.ORGAN 1A
    {0x1f218cc9bdf8d42cULL, {9, 7, 0, 6}}, // 25/30 Clavinet 1
    {0xf3e5bd8e70419083ULL, {8, 10, 5, 9}}, // 26/01 SOLO  CLAV
    {0x2f46195dedf0a137ULL, {2, 25, 7, 21}}, // 26/11 OrganEyesY
    {0xdbb864805bdfbad5ULL, {0, 19, 0, 24}}, // 27/03 SoftOrgan
    {0x85999b8700280ed0ULL, {5, 18, 0, 10}}, // 27/17 Clav.Mod
    {0xb160385a41f22782ULL, {1, 7, 0, 12}}, // 27/18 BS/Piano13
    {0xc56fbf7a8d4d36e2ULL, {0, 6, 0, 40}}, // 27/24 PIPE ORGAN
    {0xc3c0a864ed30e289ULL, {2, 17, 3, 18}}, // 27/28 DIG.ORGAN1
    {0xe26561a3d05f1c86ULL, {2, 24, 7, 19}}, // 28/05 CastePiano
    {0x16305e7aa58dd285ULL, {0, 7, 0, 32}}, // 28/16 BACH ORGAN
    {0x48e194b656c0d633ULL, {0, 2, 0, 18}}, // 28/29 PIANO
    {0xfa50c818c2d7491cULL, {2, 29, 4, 17}}, // 30/18 ElecPian12
    {0x9441525b3356e679ULL, {7, 10, 0, 7}}, // 30/24 Ricks.Clav
    {0xbfdfd178f9844159ULL, {4, 24, 0, 11}}, // 30/27 Chor.Clavi
    {0x94d4f43cc8ac780dULL, {0, 3, 0, 23}}, // 30/30 GRANDPIANO
    {0x75570037e75510e7ULL, {1, 8, 11, 17}}, // 31/08 Harpsitar
    {0xf1b077a3e2137b6dULL, {6, 14, 6, 9}}, // 31/11 SYNC.CLAV2
    {0xa56e2405cfe675a2ULL, {2, 23, 3, 16}}, // 31/13 E.PIANO 11
    {0x6589c34cc62b8153ULL, {12, 5, 0, 5}}, // 32/16 FunkClav.4
    {0x1ee4c52952037a3cULL, {1, 16, 3, 19}}, // 32/30 FmPiano.03
};

inline const Levels* lookup(const char* packed) {
    uint64_t id=14695981039346656037ULL;
    for(int i=0;i<128;++i) id=(id ^ static_cast<uint8_t>(packed[i]))*1099511628211ULL;
    for(const auto& preset:presets)
        if(preset.voice==id) return &preset.levels;
    return nullptr;
}
}
